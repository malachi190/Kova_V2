# Kova learning notes

Concepts used while building Kova, in plain language, with pointers into the code.

## Contents

**Phase 0 · Setup**
- [Modular monolith + Spring Modulith](#modular-monolith--spring-modulith)
- [Spring profiles: one jar, two roles](#spring-profiles-one-jar-two-roles)
- [Virtual threads](#virtual-threads)
- [Money as integer kobo](#money-as-integer-kobo)
- [UUIDv7 and public refs](#uuidv7-and-public-refs)
- [Flyway migrations](#flyway-migrations)
- [Problem Details error format](#problem-details-error-format)
- [Transactional outbox](#transactional-outbox)
- [FOR UPDATE SKIP LOCKED](#for-update-skip-locked)
- [RabbitMQ topology: topic exchange, retry queues, DLQ](#rabbitmq-topology-topic-exchange-retry-queues-dlq)
- [Publisher confirms and manual ack](#publisher-confirms-and-manual-ack)
- [Idempotent consumers](#idempotent-consumers)
- [Structured logging, MDC and tracing](#structured-logging-mdc-and-tracing)
- [Testcontainers](#testcontainers)

---

## Phase 0 · Setup

### Modular monolith + Spring Modulith
- **What it is:** one deployable app, split inside into modules with strict boundaries, as if they were separate services but without the network. Spring Modulith reads your package structure and checks those boundaries.
- **How Kova uses it:** every top-level package under `com.kova` is a module (`identity`, `orders`, `ledger`, …), each with a `package-info.java` carrying `@ApplicationModule`. `shared` is marked `OPEN` so all modules may use it. `ModularityTests.verifiesModuleBoundaries()` fails the build on illegal access or cycles; `writesModuleDocumentation()` draws diagrams into `target/spring-modulith-docs`. See ADR 0001.
- **Keywords to research:** `modular monolith`, `Spring Modulith`, `ApplicationModules.verify`, `@NamedInterface`, `bounded context`, `ArchUnit`
- **Interview angle:** "We kept microservice-style boundaries, enforced by a test, while keeping one deploy and one database: cheap to run, easy to split later."

### Spring profiles: one jar, two roles
- **What it is:** a profile is a named set of config and beans that is only active when you switch it on. The same code can behave differently depending on which profiles are active.
- **How Kova uses it:** `application-api.yml` and `application-worker.yml` set ports and turn features on/off; `@Profile("worker")` on `OutboxRelay` and `WorkerSchedulingConfig` keeps background work out of the API. `RoleGuard` (registered in `META-INF/spring.factories`) stops startup if neither role is active. `local` and `test` are environment profiles layered on top.
- **Keywords to research:** `Spring profiles`, `@Profile`, `spring.profiles.active`, `profile-specific properties`, `ApplicationListener`, `spring.factories`
- **Interview angle:** "API and worker are the same artifact with different profiles, so they can't drift apart but still scale and restart separately."

### Virtual threads
- **What it is:** Java 21+ threads managed by the JVM instead of the OS. They are cheap, so a blocked call (DB, HTTP) no longer wastes an expensive OS thread.
- **How Kova uses it:** `spring.threads.virtual.enabled: true` in `application.yml`. Tomcat requests, `@Scheduled` jobs and Rabbit listeners all run on virtual threads, so plain blocking code (JDBC, `RestClient`) scales well.
- **Keywords to research:** `Project Loom`, `virtual threads`, `thread pinning`, `structured concurrency`, `blocking vs reactive`
- **Interview angle:** "Virtual threads let us write simple blocking code and still handle many concurrent requests, without going reactive."

### Money as integer kobo
- **What it is:** floating-point numbers can't represent most decimals exactly (`0.1 + 0.2 != 0.3`). Money is therefore stored as whole units of the smallest currency unit.
- **How Kova uses it:** `shared/money/Money.java` is a record around a `long` of kobo. It refuses negatives, uses `Math.addExact` etc. so overflow throws instead of wrapping, and only converts to naira for display. `MoneyTest` includes jqwik property tests that try thousands of random amounts.
- **Keywords to research:** `floating point money`, `minor units`, `BigDecimal`, `Java records`, `property-based testing`, `jqwik`
- **Interview angle:** "All money is integer kobo end to end; floats never touch it, and arithmetic overflow fails loudly."

### UUIDv7 and public refs
- **What it is:** a UUIDv7 starts with a timestamp, so IDs created later sort later. Random UUIDs (v4) scatter inserts across the index; v7 appends to the end, which keeps Postgres indexes fast.
- **How Kova uses it:** `shared/id/UuidV7.java` generates them (no library needed). Humans get a short `PublicRef` like `KV-7F3K9Q` (`shared/id/PublicRef.java`) from an alphabet without look-alike characters (0/O, 1/I/L).
- **Keywords to research:** `UUIDv7`, `RFC 9562`, `B-tree index locality`, `Crockford base32`, `surrogate vs natural keys`
- **Interview angle:** "Primary keys are time-ordered UUIDv7 for index performance; customers see a short, unambiguous reference instead."

### Flyway migrations
- **What it is:** versioned SQL scripts applied in order at startup, tracked in a `flyway_schema_history` table. The database schema lives in Git like code.
- **How Kova uses it:** scripts live in `src/main/resources/db/migration/<module>/V<n>__description.sql`; Flyway scans all subfolders. `V1__shared_baseline.sql` creates `outbox`, `processed_messages` and Modulith's `event_publication`. Hibernate is set to `ddl-auto: validate`: it checks the schema but never changes it.
- **Keywords to research:** `Flyway`, `schema migration`, `versioned vs repeatable migrations`, `ddl-auto validate`, `expand and contract`
- **Interview angle:** "Schema changes are reviewed SQL in Git, applied automatically on deploy; Hibernate only validates."

### Problem Details error format
- **What it is:** RFC 9457 defines a standard JSON shape for HTTP errors (`type`, `title`, `status`, `detail`, `instance`), served as `application/problem+json`.
- **How Kova uses it:** `shared/error/GlobalExceptionHandler.java` turns every exception into Problem Details and adds `code` (stable, machine-readable, e.g. `ORDER_NOT_FOUND`) and `requestId`. Validation errors add an `errors` list. Unexpected errors never leak internals. `KovaException` is the base for business errors. Tested in `ErrorFormatTest`.
- **Keywords to research:** `RFC 9457`, `ProblemDetail`, `@RestControllerAdvice`, `ResponseEntityExceptionHandler`, `Bean Validation`
- **Interview angle:** "Every error has one shape with a stable code, so the frontend can handle errors generically and support can trace them by request id."

### Transactional outbox
- **What it is:** you can't commit to a database and publish to a message broker atomically. The outbox pattern writes the event into a DB table in the same transaction as the business change; a separate process publishes it afterwards.
- **How Kova uses it:** `shared/outbox/Outbox.java` inserts into `outbox` and requires an existing transaction (`Propagation.MANDATORY`). `OutboxRelay` (worker) publishes rows and marks them sent. `OutboxRelayIT` proves committed events arrive and rolled-back ones never do. See ADR 0002.
- **Keywords to research:** `transactional outbox`, `dual write problem`, `at-least-once delivery`, `change data capture`, `Debezium`
- **Interview angle:** "We avoid the dual-write problem with an outbox: if the order commits, the event will be published; if it rolls back, the event never existed."

### FOR UPDATE SKIP LOCKED
- **What it is:** a Postgres locking clause. `FOR UPDATE` locks the selected rows; `SKIP LOCKED` makes other transactions skip rows already locked instead of waiting. It turns a table into a safe work queue.
- **How Kova uses it:** `OutboxRelay.relayBatch()` selects up to 100 unsent rows with it, so two workers never publish the same row. The same pattern will drive the Phase 2 sweeper jobs (expiry, auto-release).
- **Keywords to research:** `SELECT FOR UPDATE`, `SKIP LOCKED`, `row-level locking`, `Postgres as a queue`, `MVCC`
- **Interview angle:** "Multiple workers pull from the same table concurrently without double-processing, thanks to SKIP LOCKED."

### RabbitMQ topology: topic exchange, retry queues, DLQ
- **What it is:** producers publish to an *exchange*; *bindings* route messages to *queues* by routing key. A topic exchange matches patterns like `order.*`. A dead-letter exchange (DLX) catches messages that expire or are rejected.
- **How Kova uses it:** one exchange `kova.events`; routing key = event type. `ConsumerQueues.declare(...)` builds, per consumer: a main queue, three retry queues whose message TTL (10s, 1m, 5m) dead-letters back to the main queue, and a DLQ. The default exchange (routing key = queue name) reaches them without extra exchanges.
- **Keywords to research:** `AMQP 0-9-1`, `topic exchange`, `routing key`, `dead letter exchange`, `message TTL`, `delayed retry`, `poison message`
- **Interview angle:** "Failures retry with backoff using TTL queues, and anything still failing is parked in a DLQ for inspection instead of blocking the queue."

### Publisher confirms and manual ack
- **What it is:** *publisher confirms* = the broker tells the producer "I have safely stored this message". *Manual ack* = the consumer tells the broker "done, delete it" only after finishing, so a crash means redelivery, not loss.
- **How Kova uses it:** `publisher-confirm-type: simple`; the relay calls `waitForConfirmsOrDie` before marking rows sent. Listeners use `acknowledge-mode: manual`, `prefetch: 10`; `ConsumerSupport` acks only after the DB transaction commits.
- **Keywords to research:** `publisher confirms`, `consumer acknowledgements`, `prefetch / QoS`, `at-least-once vs exactly-once`
- **Interview angle:** "Neither side forgets a message: the producer waits for confirms and the consumer acks only after its transaction commits."

### Idempotent consumers
- **What it is:** with at-least-once delivery a message can arrive twice. An idempotent consumer produces the same result whether it handles a message once or many times.
- **How Kova uses it:** `ConsumerSupport` inserts `(consumer, eventId)` into `processed_messages` with `ON CONFLICT DO NOTHING` inside the handler's transaction. Zero rows inserted means "already done": skip. If the handler fails, the insert rolls back too, so retries still run. Tested in `ConsumerSupportIT`.
- **Keywords to research:** `idempotency`, `deduplication`, `inbox pattern`, `ON CONFLICT DO NOTHING`, `exactly-once effect`
- **Interview angle:** "Delivery is at-least-once but effects are exactly-once, because each consumer records what it has processed in the same transaction."

### Structured logging, MDC and tracing
- **What it is:** structured logs are JSON lines instead of free text, so tools can search fields. The MDC (Mapped Diagnostic Context) is a per-thread map whose values are added to every log line. A trace id follows one request across components.
- **How Kova uses it:** `logging.structured.format.console: logstash` in `application.yml` (readable text in `local`). `RequestIdFilter` puts `requestId` in the MDC and the `X-Request-Id` header; Micrometer Tracing (Brave) adds `traceId`/`spanId`. See ADR 0003.
- **Keywords to research:** `structured logging`, `MDC`, `Micrometer Tracing`, `W3C trace context`, `correlation id`, `Logback`
- **Interview angle:** "Any error a user reports comes with a request id that finds every log line for that request."

### Testcontainers
- **What it is:** a library that starts real services (Postgres, RabbitMQ, Redis) in Docker for tests and throws them away after, so tests run against the real thing instead of mocks or H2.
- **How Kova uses it:** `TestcontainersConfiguration` declares the containers with `@ServiceConnection`, which wires their random ports into Spring. `IntegrationTest` is the base class (both roles, `test` profile with fast retry timers). Spring caches the context, so all `*IT` classes share one set of containers. `TestKovaApplication` runs the whole app against containers from your IDE.
- **Keywords to research:** `Testcontainers`, `@ServiceConnection`, `Spring test context caching`, `integration vs unit tests`, `Awaitility`
- **Interview angle:** "Integration tests hit real Postgres and RabbitMQ in containers, so what passes in CI behaves the same in production."
