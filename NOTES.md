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

**Phase 1 · Identity**
- [Spring Security filter chain + OAuth2 Resource Server](#spring-security-filter-chain--oauth2-resource-server)
- [Refresh token rotation and reuse detection](#refresh-token-rotation-and-reuse-detection)
- [BFF pattern and httpOnly cookies](#bff-pattern-and-httponly-cookies)
- [Password hashing with Argon2id](#password-hashing-with-argon2id)
- [One-time codes: HMAC, TTL and atomic checks](#one-time-codes-hmac-ttl-and-atomic-checks)
- [TOTP two-factor codes](#totp-two-factor-codes)
- [Field encryption with AES-GCM](#field-encryption-with-aes-gcm)
- [Rate limiting with token buckets](#rate-limiting-with-token-buckets)
- [Audit log through the outbox](#audit-log-through-the-outbox)
- [Ports and adapters: providers behind interfaces](#ports-and-adapters-providers-behind-interfaces)
- [Cursor pagination](#cursor-pagination)
- [Contract-first types: OpenAPI → TypeScript](#contract-first-types-openapi--typescript)
- [Spring test context caching and pausing](#spring-test-context-caching-and-pausing)
- [Liveness, readiness and startup dependency checks](#liveness-readiness-and-startup-dependency-checks)
- [Design tokens, fonts and route groups](#design-tokens-fonts-and-route-groups)

**Phase 2 · Escrow engine**
- [Double-entry ledger](#double-entry-ledger)
- [Idempotency keys](#idempotency-keys)
- [State machines for orders](#state-machines-for-orders)
- [Escrow and timers](#escrow-and-timers)
- [Webhooks: verify, store, re-ask](#webhooks-verify-store-re-ask)
- [Calling a payment provider safely](#calling-a-payment-provider-safely)
- [Presigned uploads to object storage](#presigned-uploads-to-object-storage)
- [Reconciliation](#reconciliation)
- [Events fan out to notifications](#events-fan-out-to-notifications)
- [Breaking a module cycle](#breaking-a-module-cycle)
- [Server-rendered first page, client after](#server-rendered-first-page-client-after)
- [Spring picks beans by their real class](#spring-picks-beans-by-their-real-class)
- [Search with Postgres: full text + trigrams](#search-with-postgres-full-text--trigrams)

**Phase 3 · Marketplace**
- [A tree in a table (adjacency list)](#a-tree-in-a-table-adjacency-list)
- [Proof of delivery: one-time codes and capability links](#proof-of-delivery-one-time-codes-and-capability-links)
- [Password reset without leaking accounts](#password-reset-without-leaking-accounts)
- [Retries and side effects: once per recipient](#retries-and-side-effects-once-per-recipient)
- [Keyset pagination: "Load more" without limits](#keyset-pagination-load-more-without-limits)
- [Background image processing](#background-image-processing)
- [Moderation: people decide, software helps](#moderation-people-decide-software-helps)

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

---

## Phase 1 · Identity

### Spring Security filter chain + OAuth2 Resource Server
- **What it is:** Spring Security is a chain of servlet filters that runs before your controllers. The OAuth2 Resource Server part reads `Authorization: Bearer <token>`, checks the JWT's signature and expiry, and turns its claims into a signed-in user with authorities (roles).
- **How Kova uses it:** `SecurityConfig` builds a stateless chain (no sessions, no CSRF because there are no cookies to forge), URL-level role gates (`/api/v1/admin/**` needs `ROLE_ADMIN`), and `@EnableMethodSecurity` for `@PreAuthorize`. `JwtConfig` provides the HS256 `JwtEncoder`/`JwtDecoder`; the `roles` claim becomes `ROLE_*` authorities. `ProblemAuthHandlers` makes 401/403 look like every other error. `CurrentUser.id()` reads the user id from the token. See ADR 0004.
- **Keywords to research:** `SecurityFilterChain`, `OAuth2 Resource Server`, `JWT`, `HS256 vs RS256`, `JwtAuthenticationConverter`, `@PreAuthorize`, `stateless authentication`
- **Interview angle:** "We use Spring's resource server to verify our own JWTs instead of a hand-written filter, so the security-critical parsing is framework code."

### Refresh token rotation and reuse detection
- **What it is:** a short-lived access token plus a long-lived refresh token to get new ones. *Rotation* means each refresh token works once and is replaced. *Reuse detection*: if an already-used token shows up again, someone copied it, so the whole chain ("family") is revoked.
- **How Kova uses it:** `TokenService.refresh` locks the token row (`findForUpdate`, `SELECT … FOR UPDATE`), marks it used and issues a new one in the same `family_id`. A used token → `revokeFamily` + audit + `REFRESH_TOKEN_REUSED`. Tokens are stored only as HMACs. `@Transactional(noRollbackFor = AuthException.class)` keeps the revocation even though the request fails.
- **Keywords to research:** `refresh token rotation`, `token family`, `OAuth 2.0 Security BCP`, `pessimistic locking`, `noRollbackFor`
- **Interview angle:** "A stolen refresh token gets one use at most: the moment either party reuses it, both are signed out."

### BFF pattern and httpOnly cookies
- **What it is:** Backend-for-frontend: a thin server layer owned by the frontend that talks to the API for it. An `httpOnly` cookie cannot be read by JavaScript, so an XSS bug cannot steal it.
- **How Kova uses it:** Next.js route handlers (`frontend/src/app/api/auth/*`) call Spring, move the refresh token into the `kova_rt` cookie (`httpOnly`, `SameSite=Strict`, `Path=/api/auth`) and return only the access token, which `token-store.ts` keeps in memory. On reload, `/api/auth/refresh` restores the session from the cookie. Other calls go `/api/v1/*` → Next rewrite → Spring, so there is one origin and no CORS.
- **Keywords to research:** `backend for frontend`, `httpOnly cookie`, `SameSite`, `XSS`, `CSRF`, `token storage in SPAs`, `Next.js route handlers`, `rewrites`
- **Interview angle:** "The browser never holds a long-lived credential: the refresh token is in a cookie JavaScript can't read, and the access token lives 15 minutes in memory."

### Password hashing with Argon2id
- **What it is:** passwords are stored as slow, salted, memory-hard hashes, so a leaked database is expensive to crack. Argon2id is the current recommendation (OWASP).
- **How Kova uses it:** `PasswordConfig` → `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()` (needs BouncyCastle). `AuthService` checks a dummy hash when the user doesn't exist, so "no such account" takes as long as "wrong password" (no user enumeration by timing). Five failures lock the account for 15 minutes (`User.recordFailedLogin`).
- **Keywords to research:** `Argon2id`, `bcrypt vs Argon2`, `password salting`, `timing attack`, `user enumeration`, `account lockout`
- **Interview angle:** "Passwords use Argon2id, and login takes the same time whether or not the email exists."

### Field encryption with AES-GCM
- **What it is:** encrypting single columns (like a BVN) before saving them. AES-GCM encrypts *and* authenticates: a tampered value fails to decrypt. A fresh random IV each time means equal values look different.
- **How Kova uses it:** `FieldEncryptor` stores `base64(version | IV | ciphertext+tag)`. A context string (`vendor.bvn`, `identity.totp`) is bound in as associated data, so a value copied to another column won't decrypt. The BVN is decrypted only in the worker, right before calling the KYC provider; logs show only the last 4 digits.
- **Keywords to research:** `AES-GCM`, `authenticated encryption`, `IV / nonce`, `AAD (associated data)`, `envelope encryption`, `key rotation`
- **Interview angle:** "Sensitive fields are encrypted at the application layer with AES-GCM, so a database dump alone reveals nothing."

### Rate limiting with token buckets
- **What it is:** each client has a bucket of N tokens that refills over time; each request takes one; an empty bucket means 429 Too Many Requests. Keeping buckets in Redis makes the limit shared across servers.
- **How Kova uses it:** `RateLimiter` (Bucket4j on Redis, compare-and-swap). `@RateLimit("login")` on controller methods limits per IP via `RateLimitInterceptor`; services call `RateLimiter.check("otp-send", email)` for per-subject limits. Policies are config (`kova.rate-limits.policies`). The response carries `Retry-After`.
- **Keywords to research:** `token bucket`, `leaky bucket`, `Bucket4j`, `distributed rate limiting`, `HTTP 429`, `Retry-After`
- **Interview angle:** "Rate limits are token buckets in Redis, per IP at the edge and per email/user in the service."

### Audit log through the outbox
- **What it is:** an append-only record of who did what, when, from where, with before/after values. It must never miss a committed action or record a rolled-back one.
- **How Kova uses it:** `AuditTrail.record(...)` writes an `audit.recorded` event to the outbox inside the action's own transaction; the worker's `admin.audit` consumer (`AuditLogWriter`) inserts it into `audit_log`. A Postgres trigger rejects UPDATE/DELETE on that table. Admins read it at `GET /api/v1/admin/audit-log`.
- **Keywords to research:** `audit trail`, `append-only table`, `Postgres triggers`, `transactional outbox`, `non-repudiation`
- **Interview angle:** "Audit entries ride the same transaction as the action they describe, and the database itself refuses to edit them."

### Ports and adapters: providers behind interfaces
- **What it is:** business code depends on an interface ("port") it owns; each outside service gets an implementation ("adapter"). Swapping providers means swapping adapters, not rewriting logic.
- **How Kova uses it:** `KycProvider` and `BankingProvider` (vendor), `EmailSender`/`SmsSender` (notifications). `@ConditionalOnProperty` picks the adapter from config (`kova.kyc.provider=simulated`). The simulators are deterministic (the last digit decides) so tests and manual runs hit every path, including a provider outage that exercises retries and the DLQ. See ADR 0006.
- **Keywords to research:** `hexagonal architecture`, `ports and adapters`, `@ConditionalOnProperty`, `test doubles`, `dependency inversion`
- **Interview angle:** "Each KYC vendor is one adapter class behind our own interface; we built and tested the whole flow before having any vendor keys."

### Cursor pagination
- **What it is:** instead of `page=7` (OFFSET), the client passes a pointer to the last item it saw and gets the next items after it. Stable while new rows arrive, and fast at any depth.
- **How Kova uses it:** `AuditLogQuery.page` orders by `(occurred_at, id)` descending and returns `nextCursor` (the last id). The next query uses a row comparison `(occurred_at, id) < (…)` that the index answers directly.
- **Keywords to research:** `keyset pagination`, `cursor pagination`, `OFFSET performance`, `row value comparison`
- **Interview angle:** "Lists use keyset pagination, so page 1,000 is as fast as page 1 and nothing is skipped when new rows arrive."

### Contract-first types: OpenAPI → TypeScript
- **What it is:** the API describes itself in an OpenAPI document; a generator turns it into TypeScript types so the frontend can't call endpoints wrongly.
- **How Kova uses it:** springdoc serves the spec; `OpenApiSpecIT` writes it to `docs/api/openapi.json`. `OpenApiNullability` marks record fields required unless `@Nullable`, so types are exact. `pnpm gen:api` (openapi-typescript) creates `schema.d.ts`; `openapi-fetch` uses it in `client.ts`. CI fails if either file is stale.
- **Keywords to research:** `OpenAPI`, `springdoc`, `openapi-typescript`, `openapi-fetch`, `contract testing`, `JSpecify @Nullable`
- **Interview angle:** "Changing the backend contract breaks the frontend build in CI, not the app in production."

### Spring test context caching and pausing
- **What it is:** Spring reuses one application context across test classes with the same configuration. Since Spring 6.2, a cached context that isn't being used is *paused*: its `Lifecycle` beans are stopped, then restarted when a test needs it again.
- **How Kova uses it:** this bit us: Bucket4j borrowed the Redis client from Spring's connection factory; when a `@WebMvcTest` ran in between, the factory was stopped and restarted with a new client, and Bucket4j kept the old, closed connection. Fix: `RateLimitConfig` gives Bucket4j its own `RedisClient` bean (same connection details, own lifecycle).
- **Keywords to research:** `Spring TestContext caching`, `context pausing`, `SmartLifecycle`, `LettuceConnectionFactory`, `bean lifecycle`
- **Interview angle:** "A test-only failure exposed a real lifecycle coupling; we fixed the design rather than the test."

### Liveness, readiness and startup dependency checks
- **What it is:** *liveness* answers "is the process alive?" (if not, restart it); *readiness* answers "can it serve traffic right now?" (if not, send traffic elsewhere and wait). A service can be alive but not ready, e.g. while Redis is down. "Fail fast" (refuse to start) vs "start and report" is a design choice.
- **How Kova uses it:** owner's choice: start and report. `DependencyReport` pings Postgres, Redis, mail (and RabbitMQ on the worker) once the app is up and logs one `UP/DOWN` line. `/actuator/health/readiness` includes db + redis. A request that hits a missing service gets 503 + `Retry-After` from `GlobalExceptionHandler`. Postgres can't be optional because Flyway migrates at startup; a `FailureAnalyzer` (registered in `META-INF/spring.factories`) turns that crash into two readable lines. The rate limiter connects lazily so a down Redis doesn't block startup.
- **Keywords to research:** `liveness vs readiness probe`, `Spring Boot Actuator health groups`, `FailureAnalyzer`, `fail fast`, `graceful degradation`, `HTTP 503 Retry-After`, `lazy initialization`
- **Interview angle:** "If Redis dies, the API stays up, tells the load balancer it isn't ready, and answers 503 with a retry hint instead of crashing or throwing 500s."

### Design tokens, fonts and route groups
- **What it is:** design tokens are named values (colours, radii, fonts) that every component uses instead of raw values, so the look changes in one place. Next.js *route groups* (`(name)` folders) give pages different layouts without changing their URLs.
- **How Kova uses it:** tokens live in `frontend/src/app/globals.css` (`--forest`, `--leaf`, `--sun`, `--mint`) and are exposed to Tailwind with `@theme inline`, so classes like `bg-forest` work; shadcn's own variables (`--primary`, …) point at the same values. Fonts come from `next/font/google`, which self-hosts and subsets them (no request to Google at runtime). `(site)` pages get the header and footer; `(auth)` pages get the split sign-in layout. See SYSTEM.md §18.1.
- **Keywords to research:** `design tokens`, `Tailwind v4 @theme`, `CSS custom properties`, `next/font`, `font-display swap`, `Next.js route groups`, `prefers-reduced-motion`, `WCAG contrast`
- **Interview angle:** "The whole palette is six CSS variables; swapping the brand colour is a one-line change, and contrast was checked against WCAG AA."

---

## Phase 2 · Escrow engine

### Double-entry ledger
- **What it is:** every money movement is a *journal entry* of two or more lines, debits on one side and credits on the other, that must add up to the same total. Balances are never edited directly; they are the sum of the lines. Money can't appear or vanish, because every kobo taken from one account lands in another.
- **How Kova uses it:** `com.kova.ledger`. Accounts like `PAYSTACK_CLEARING`, `VENDOR_PENDING` (escrow), `VENDOR_AVAILABLE`, `PLATFORM_FEE_REVENUE`. A payment of ₦26,125 becomes one entry: clearing + Paystack fee on the debit side, vendor pending + Kova fee + payout reserve on the credit side. `LedgerEntries` builds every entry type, so no caller picks sides by hand. Postgres double-checks: a deferred trigger refuses an unbalanced entry at COMMIT, and other triggers make the journal append-only. See SYSTEM.md §10.
- **Keywords to research:** `double-entry bookkeeping`, `debit and credit normal balance`, `journal entry`, `trial balance`, `chart of accounts`, `append-only ledger`, `deferred constraint trigger`
- **Interview angle:** "Wallet balances aren't a column someone updates; they're derived from an append-only journal where every entry balances, enforced in code and by a database trigger. A bug can't silently create money."

### Idempotency keys
- **What it is:** an *idempotent* operation gives the same result whether it runs once or five times. An idempotency key is a unique name for one intended action; the second attempt with the same key returns the first result instead of acting again.
- **How Kova uses it:** Three places. Ledger entries carry `idempotency_key` (`buyer-paid:<order>`, `release:<order>`) with a UNIQUE constraint, so a redelivered message can't book a payment twice. Withdrawals take an `Idempotency-Key` header: a double-tap on "Withdraw" returns the same withdrawal. Paystack calls use our reference (order ref, withdrawal id), so a retried transfer is recognised as a duplicate by Paystack.
- **Keywords to research:** `idempotency key`, `Idempotency-Key header (Stripe)`, `at-least-once delivery`, `exactly-once effect`, `INSERT … ON CONFLICT DO NOTHING`, `retry safety`
- **Interview angle:** "The network can always fail after the work is done but before the answer arrives, so every money action has a key; retrying is safe by design rather than by luck."

### State machines for orders
- **What it is:** a *state machine* lists the states a thing can be in and the only moves allowed between them. Anything else is refused, which turns a whole class of bugs ("shipped an order that was refunded") into a clear error.
- **How Kova uses it:** `orders.domain.OrderStatus` holds an `ALLOWED` map (PAID → SHIPPED, SHIP_OVERDUE, REFUNDING; SHIPPED → COMPLETED, DISPUTED …). `Order.moveTo` checks it. Every move happens in one transaction with the order row locked (`SELECT … FOR UPDATE`): change state, write `order_events` history, write the outbox event, post the ledger entry. No library, just an enum and a map.
- **Keywords to research:** `finite state machine`, `state transition table`, `pessimistic locking`, `SELECT FOR UPDATE`, `optimistic locking @Version`, `event history / audit trail`
- **Interview angle:** "The order's lifecycle is a table, not scattered if-statements; an illegal move fails loudly, and each move is atomic with its money and its event."

### Escrow and timers
- **What it is:** *escrow* means a neutral party holds the money until both sides have done their part. Timers make sure nothing waits forever: a seller who never ships, or a buyer who never confirms.
- **How Kova uses it:** Paid money sits in `VENDOR_PENDING`. The seller has the delivery window (from payment) to ship, plus 24 h grace, or the buyer is refunded automatically. After shipping the buyer has 48 h to confirm or open a dispute; then the money is released anyway. Deadlines are columns on the order (`ship_by`, `grace_until`, `auto_release_at`), and `OrderSweeper` jobs act on due rows every minute.
- **Keywords to research:** `escrow`, `deadline columns vs delayed messages`, `sweeper / reaper job`, `scheduled tasks`, `ShedLock`, `cron time zones`
- **Interview angle:** "Every state that waits on a person has a deadline stored on the row; a minute-by-minute sweeper moves stuck orders on, so money is never stuck."

### Webhooks: verify, store, re-ask
- **What it is:** a *webhook* is the payment provider calling you when something happens. It can arrive twice, late, out of order, or be forged, so you check the signature, store it, answer fast, and do the real work later.
- **How Kova uses it:** `PaystackWebhookController` checks `x-paystack-signature` (HMAC-SHA512 of the raw body with the secret key), saves the event in `payment_webhook_events` with a dedup key, writes an outbox event and returns 200. A worker then **asks Paystack directly** (Verify Transaction, transfer status) and acts on that answer, not on the webhook body. The buyer's return page calls the same verify, so an order is paid even if the webhook never arrives (e.g. on localhost).
- **Keywords to research:** `webhook signature HMAC`, `constant-time comparison`, `replay`, `at-least-once webhooks`, `inbox pattern`, `verify transaction API`, `never trust the redirect`
- **Interview angle:** "A webhook is a hint, not a fact. We authenticate it, record it, then confirm with the provider before money moves."

### Calling a payment provider safely
- **What it is:** external calls can hang, fail, or succeed without telling you. Safe clients set timeouts, never hold a database transaction open while waiting, and only retry calls that are safe to repeat.
- **How Kova uses it:** `PaystackClient` uses connect/read timeouts (5 s / 20 s). Orders and withdrawals are saved first (one transaction), Paystack is called **after** commit, then the result is saved in a second transaction. Unknown outcomes (timeout) are resolved by the stuck-refund / stuck-withdrawal jobs, which ask for the status. A refund first checks whether one already exists. A down provider turns into 503 `PAYMENT_PROVIDER_UNAVAILABLE`.
- **Keywords to research:** `timeouts connect vs read`, `don't call remote services inside a DB transaction`, `unknown outcome`, `retry only idempotent calls`, `circuit breaker`, `HTTP 503`
- **Interview angle:** "I never hold a row lock while waiting on Paystack, and every call that might be retried is either read-only or keyed so a repeat is harmless."

### Presigned uploads to object storage
- **What it is:** a *presigned URL* is a short-lived link the server signs that lets the browser upload one file directly to storage (S3/R2) without the file passing through your API or the browser ever seeing your keys.
- **How Kova uses it:** `POST /vendor/listings/{id}/photos/uploads` returns a 10-minute `PUT` URL for a key under `listings/<id>/`. The browser uploads straight to Cloudflare R2. Then the app tells the API the key; the server `HEAD`s the object to check it exists, its type (jpeg/png/webp) and size (≤ 5 MB) before attaching it. R2 speaks the S3 API, so it's the AWS SDK with a different endpoint. Dispute photos work the same way.
- **Keywords to research:** `presigned URL`, `S3 API`, `Cloudflare R2`, `CORS for direct uploads`, `HEAD object`, `content-type validation`, `object key design`
- **Interview angle:** "Big files skip the API entirely; the server only signs a narrow permission and validates the result afterwards."

### Reconciliation
- **What it is:** checking your own records against an independent source (and against themselves) on a schedule, so mistakes are found by you, the same day, instead of by an angry user months later.
- **How Kova uses it:** `admin.application.Reconciliation` runs at 02:00 Lagos: debits = credits; each stored balance equals its journal lines; total escrow in the ledger = price of all orders still holding money; what Paystack says it collected yesterday = what we booked. Results go to `reconciliation_runs` and any problem is logged as `ALERT`, which the log-based alert picks up.
- **Keywords to research:** `reconciliation`, `ledger invariants`, `settlement report`, `three-way match`, `drift detection`, `alerting on logs`
- **Interview angle:** "Correct code is the first line of defence; a nightly reconciliation that compares against Paystack is the second, and it's cheap."

### Events fan out to notifications
- **What it is:** one event can have many listeners. Each listener gets its own queue, so a slow or broken one never holds back the others.
- **How Kova uses it:** Order, wallet and dispute events (from the outbox) feed two consumers: `notifications.in-app` writes the bell rows, `notifications.email` sends emails. `ActivityMessages` decides who hears what, in one place. Emails use one React Email template (`notice`) exported to Thymeleaf with loops (`th:each`) and conditions (`th:if`). PDF receipts are made only when someone clicks (Thymeleaf XHTML → Flying Saucer → PDF), so nothing is stored.
- **Keywords to research:** `pub/sub fan-out`, `one queue per consumer`, `topic exchange routing keys`, `notification preferences`, `HTML to PDF`, `Flying Saucer / OpenPDF`
- **Interview angle:** "The order code just emits `order.paid`; it doesn't know emails or the bell exist. Adding SMS later is a third consumer, not a change to orders."

### Breaking a module cycle
- **What it is:** a *dependency cycle* is A → B → … → A between modules. It means none of them can be understood or changed alone. Spring Modulith's test fails the build when one appears.
- **How Kova uses it:** Adding receipts made notifications read orders, orders read catalog, catalog read vendor, vendor read identity, and identity called notifications to send codes: a cycle. The fix was to move the small `Notifier` interface into `shared.notify`. Identity now depends on an interface in the shared kernel; notifications implements it. Same trick as the `Cleanup` interface for the nightly job.
- **Keywords to research:** `dependency inversion principle`, `acyclic dependencies principle`, `Spring Modulith verify()`, `ArchUnit`, `shared kernel`
- **Interview angle:** "When a cycle appears I look for the one call that points the wrong way and invert it with an interface owned by the lower layer."

### Server-rendered first page, client after
- **What it is:** the server sends a page that already contains the content (good for slow phones, link previews and search engines), and the browser takes over from there for anything interactive or signed-in.
- **How Kova uses it:** the home page's *Just listed* grid and `/listings/[id]` are fetched on the server (`lib/server/public-api.ts`) inside `<Suspense>`, so the hero shows instantly and the grid streams in. That first page is handed to a client component as TanStack Query `initialData`; *Show more* then fetches the next cursor page from the browser. Signed-in pages (orders, seller, admin) are client components, because the access token lives only in browser memory (ADR 0004).
- **Keywords to research:** `SSR vs CSR`, `React Server Components`, `Suspense streaming`, `Next.js Cache Components`, `TanStack Query initialData`, `useInfiniteQuery`, `cursor pagination`
- **Interview angle:** "Public pages render on the server for speed and SEO; private pages render in the browser where the token is. The same API serves both."

### Spring picks beans by their real class
- **What it is:** when Spring injects an interface, it looks at every bean's *actual* class, not the return type written on the `@Bean` method. One object that implements two interfaces counts for both.
- **How Kova uses it:** `PaystackClient` implements `PaymentGateway` and `PayoutGateway`. Locally, payments are real Paystack but payouts are simulated, and the app refused to start: two payout gateways. The tests never caught it because they simulate both; the smoke test did. Fix: each `@Bean` wraps the client in a small class that implements only its own interface (`PaymentsConfig`), and `PaymentsConfigTest` starts the config with every provider mix.
- **Keywords to research:** `Spring bean resolution by type`, `NoUniqueBeanDefinitionException`, `@Primary vs @Qualifier`, `ApplicationContextRunner`, `adapter / decorator pattern`, `interface segregation`
- **Interview angle:** "Tests passed but the real configuration didn't start; I added a test that boots each provider combination, because config bugs hide where tests use different settings from production."

### Search with Postgres: full text + trigrams
- **What it is:** *full-text search* turns text into normalised words ("phones" → "phone") and finds rows containing the searched words, ranked by how well they match. *Trigrams* cut words into 3-letter pieces ("jacket" → jac, ack, cke, ket…) and compare how many pieces two words share, which forgives typos.
- **How Kova uses it:** `listings.search_vector` is a generated `tsvector` (title words weigh more than description words) with a GIN index. `ListingSearch` matches `search_vector @@ websearch_to_tsquery(q)` **or** `q <% title` (trigram word similarity, GIN index with `gin_trgm_ops`), and sorts by `ts_rank + word_similarity`. The typo threshold is lowered to 0.4 with `set_config(..., true)`, which lasts only for that transaction. Filters are added to the WHERE clause only when given, always as bound parameters. No separate search server (Elasticsearch) until Kova outgrows this.
- **Keywords to research:** `tsvector / tsquery`, `websearch_to_tsquery`, `ts_rank`, `GIN index`, `generated columns`, `pg_trgm`, `word_similarity`, `SQL injection and bound parameters`, `offset vs keyset pagination`
- **Interview angle:** "Postgres already does good search with ranking and typo tolerance; I'd move to a search engine only when relevance tuning or scale demand it, not on day one."


## Phase 3 · Marketplace

### A tree in a table (adjacency list)
- **What it is:** storing a tree by giving each row a `parent_id` pointing at another row in the same table (an *adjacency list*). Simple to change; reading deep trees needs recursive queries, but a shallow, small tree can just be loaded whole.
- **How Kova uses it:** `categories` has `parent_id`. A database trigger refuses a third level, so the rule holds even if code has a bug. The whole tree (~60 rows) is loaded into memory as one immutable snapshot and swapped after an admin change commits (`TransactionSynchronization.afterCommit`), so a rolled-back change never shows. Other servers see changes within a minute (a time-to-live). Listings point at a category by id; links use the **slug**, which never changes, so renaming a category doesn't break shared links. In-use categories are *hidden*, not deleted (a soft switch), so no listing ever points at nothing.
- **Keywords to research:** `adjacency list`, `recursive CTE (WITH RECURSIVE)`, `nested sets / materialized path / ltree`, `database triggers vs app validation`, `cache invalidation`, `TTL cache`, `afterCommit hooks`, `soft delete`, `stable slugs / permalinks`
- **Interview angle:** "For a small, rarely changing tree I load it whole and cache an immutable copy, refreshed after commit; I'd only reach for recursive queries or ltree if the tree got big or deep. Integrity rules like 'two levels max' live in the database too, not just in code."

### Proof of delivery: one-time codes and capability links
- **What it is:** a *one-time code* proves a person was there (like a bank OTP): the buyer only says it when the parcel is in their hands. A *capability link* is a URL whose secret part is the permission itself, so whoever holds it can act without an account (like a Google Docs "anyone with the link" share).
- **How Kova uses it:** each paid order gets a 6-digit code, encrypted in the database with the order id bound in, and compared in constant time. The seller gets a rider link with 256 random bits in it; only its SHA-256 hash is stored, so a database leak can't recreate links, and the link is shown once. The link alone can't mark delivery: it also needs the buyer's code. Guessing is stopped by 5 wrong codes per order (then locked; the buyer gets a security email) and a per-IP rate limit. A wrong attempt must still be saved even though the request fails, so that transaction is set not to roll back on that error. The link dies once the order is delivered or a new one is made.
- **Keywords to research:** `capability URL`, `bearer token`, `hash tokens at rest`, `constant-time comparison / timing attack`, `brute force and lockout`, `rate limiting`, `AES-GCM associated data`, `@Transactional noRollbackFor`, `proof of delivery (POD)`
- **Interview angle:** "Six digits is only a million guesses, so the code is never enough on its own: it's paired with an unguessable link, a per-order lockout and per-IP rate limits. And I store only a hash of the link token, like a password."

### Background image processing
- **What it is:** slow work (shrinking a photo) is moved out of the request into a worker that does it a moment later. The page works without it and simply gets better once it's done (*graceful degradation*).
- **How Kova uses it:** attaching a photo saves the row and an outbox event in one transaction. The worker downloads the photo, shrinks it to 640 px and uploads `<name>_thumb.jpg`. The name comes from the original's name, so doing the job twice gives the same result (*idempotent*). Until then `thumbUrl` is the full photo. Photos from before the feature got theirs because the migration inserted one event per row (a *backfill*). Two dangers are handled: a tiny file that unpacks into a gigantic picture (a *decompression bomb*; the size is read before decoding, and photos are done one at a time), and phone photos stored sideways with a "rotate me" note (EXIF). A broken file is logged and skipped, but a storage error is thrown so the message is retried. The database column is mapped read-only in JPA, so a seller saving an old copy of the listing can't erase what the worker just wrote (a *lost update*).
- **Keywords to research:** `background jobs`, `idempotency`, `backfill`, `decompression bomb`, `EXIF orientation`, `lost update problem`, `Java ImageIO SPI / ServiceLoader`, `transient vs permanent errors`, `Cache-Control immutable`
- **Interview angle:** "The user never waits for the thumbnail: the full photo is the fallback. I separate errors worth retrying (storage down) from ones that aren't (corrupt file), otherwise a bad upload loops forever."

### Moderation: people decide, software helps
- **What it is:** marketplaces mix automatic checks (cheap, dumb, instant) with human review (slow, fair). The design question is what each one is allowed to do.
- **How Kova uses it:** banned words block a listing before it's saved. Text is *normalised* first (lower case, no accents, punctuation to spaces) and matched on whole words, because matching parts of words blocks innocent text (the *Scunthorpe problem*). Reports only fill a queue; they never hide anything, or rivals would report each other off the site. One open report per person is enforced by a **partial unique index** (`UNIQUE … WHERE status = 'OPEN'`) with `ON CONFLICT DO NOTHING`, so double clicks and races are harmless. A removal is a status with a reason, not a delete: orders keep working, it can be undone, and the audit log says who did it.
- **Keywords to research:** `content moderation`, `Scunthorpe problem`, `Unicode normalization NFKD`, `partial unique index`, `ON CONFLICT DO NOTHING`, `soft delete`, `audit trail`, `report abuse / brigading`
- **Interview angle:** "Reports are a signal, not an action. If enough reports auto-hid a listing, reporting would become a weapon; so they only order the review queue."

### One payment, many orders
- **What it is:** a cart is paid once, but each seller's part has its own life. The design question is where to split: before payment, after it, or never.
- **How Kova uses it:** checkout creates one order per seller in one transaction (all or nothing) and they share a `checkout_id`, which is also Paystack's reference. Before payment they act as a group; after it each one ships, completes or refunds alone. Paystack charges one fee, so it's divided by order size using the *largest remainder method*: round everything down, then hand the leftover kobo to the biggest fractions, so the parts always add up. Prices are read live, and the buyer sends back the total they saw: if it changed, the server refuses (*optimistic check*).
- **Keywords to research:** `order splitting in marketplaces`, `all-or-nothing transaction`, `largest remainder method`, `penny allocation`, `optimistic concurrency`, `lock ordering / deadlock`, `partial refund idempotency`, `snapshotting (order lines vs live product)`
- **Interview angle:** "I kept the order as the unit of fulfilment and added only a shared payment reference. That way escrow, disputes and payouts didn't need to know carts exist."

### Changing where money goes
- **What it is:** swapping a payout account is what a thief does after taking over an account, so it gets more checks than normal edits (*step-up authentication* plus *human review*).
- **How Kova uses it:** the seller confirms with an emailed code, the new account's name must match the verified identity, an admin approves, and the old account stays in use until then. Emails go out at each step so the real owner notices. Checks run in an order that is kind to honest people: the name is checked before the code is used up.
- **Keywords to research:** `account takeover`, `step-up authentication`, `maker-checker / four-eyes principle`, `out-of-band notification`, `cooling-off period`
- **Interview angle:** "Assume the session is stolen: what still stops the money? A second channel, a name match and a person."

### Installable web app and service workers
- **What it is:** a *manifest* tells phones the site's name, icon and colours so it can sit on the home screen. A *service worker* is a small script between the page and the network that can answer when there is no connection.
- **How Kova uses it:** the worker keeps one file, `offline.html`, and shows it when a page can't load. It deliberately stores no pages or API answers: stale prices or another person's orders on a shared phone are worse than an honest "you're offline". `sw.js` is sent with `no-cache`, because an old worker stuck in browsers is very hard to fix.
- **Keywords to research:** `web app manifest`, `maskable icons`, `service worker lifecycle (install / activate / fetch)`, `skipWaiting and clients.claim`, `cache-first vs network-first`, `Workbox`
- **Interview angle:** "Offline support is a product decision. For a shop with live stock and escrow I chose network-only with a fallback page, not cached data."


## Phase 4 · Trust

### Ratings with little data (Bayesian average)
- **What it is:** a plain average lies when there are few votes: one 5-star review beats a hundred that average 4.8. A *Bayesian average* mixes in a few imaginary neutral votes, which matter a lot at first and fade as real ones arrive.
- **How Kova uses it:** the trust score adds five imaginary 4-star reviews before averaging, gives no score at all before 5 completed orders, and the badge has minimums for every part, so a brilliant average can't hide late shipping. The public still sees the honest plain average next to the number of reviews.
- **Keywords to research:** `Bayesian average`, `cold start problem`, `Wilson score interval`, `reputation systems`, `Goodhart's law`
- **Interview angle:** "I separate what's shown (plain average and count) from what decides (smoothed score with minimums). One bad review shouldn't end a new seller, and one good one shouldn't crown them."

### Derived data: recount, don't increment
- **What it is:** a stored total can be kept by adding 1 at each event, or by counting again from the source. Adding is fast, but one repeated, lost or reordered message makes it wrong forever.
- **How Kova uses it:** messages can arrive twice, so the worker recounts the seller's last 12 months from orders, disputes and reviews every time (an *idempotent* job). A Postgres *advisory lock* per seller makes two recounts take turns, so an older count can't overwrite a newer one. A nightly recount lets old orders fall out of the window. If the table were lost, it could be rebuilt.
- **Keywords to research:** `derived data / read model`, `idempotent consumer`, `pg_advisory_xact_lock`, `eventual consistency`, `materialized view`, `lost update`
- **Interview angle:** "I treat the score as a cache of facts that live elsewhere. Recounting costs a few indexed queries and removes a whole class of drift bugs."

### Suspending an account when tokens can't be recalled
- **What it is:** a self-contained access token (JWT) stays valid until it expires; the server doesn't ask the database about it on each request. So "sign out everywhere" really means "no new tokens".
- **How Kova uses it:** suspending revokes every refresh token, so the longest anyone can linger is 15 minutes, and the actions that matter (publishing) check the account anyway. Listings are paused by the worker through an event, so identity doesn't need to know the catalog exists.
- **Keywords to research:** `JWT revocation`, `short-lived access tokens`, `token denylist`, `domain events`, `separation of modules`
- **Interview angle:** "I accept a 15-minute window instead of a database lookup on every request, and guard the few actions where that window would hurt."


## Phase 5 · Chat

### WebSockets and STOMP
- **What it is:** normal web requests are one question, one answer. A *WebSocket* stays open so the server can speak first. It only carries raw text, so *STOMP* adds a small language on top: CONNECT, SUBSCRIBE to an address, MESSAGE.
- **How Kova uses it:** the server pushes to `/user/queue/chat`, an address Spring turns into "every open tab of this person". Sending a message is still a normal API call, so validation, rate limits and errors work as everywhere else. The token travels in the CONNECT frame because browsers can't add headers to a WebSocket and a token in the URL would end up in logs. The socket is cut when the token expires, or a suspended person could keep listening for hours. Pushes are sent *after commit*, so nobody sees a message that was rolled back.
- **Keywords to research:** `WebSocket handshake / upgrade`, `STOMP`, `server push vs polling vs SSE`, `heartbeats`, `exponential backoff`, `cross-site WebSocket hijacking`, `sticky sessions`, `Redis pub/sub fan-out`
- **Interview angle:** "The socket is a hint, the database is the truth. If a push is lost, the client refetches on reconnect, so I don't need guaranteed delivery over the socket."

### Idempotency keys made by the client
- **What it is:** on a bad network the message may be saved but the answer lost. The app can't tell, so it sends again. An id made by the sender lets the server spot the repeat.
- **How Kova uses it:** each message has a `clientId`; the database allows it once per conversation, and a repeat returns the first message. The page shows the text at once (*optimistic UI*) and offers "Send again" with the same id if it fails.
- **Keywords to research:** `idempotency key`, `optimistic UI`, `at-least-once + dedupe = effectively once`, `unique constraint as a guard`
- **Interview angle:** "Retries are only safe if the server can recognise them. The client names the operation, the unique index enforces it."

### Heuristics: precision and recall
- **What it is:** a rule-based detector makes two kinds of mistakes: missing a real case (low *recall*) and crying wolf (low *precision*). You can't get rid of both, so decide which one hurts more.
- **How Kova uses it:** the contact check only warns and flags, so a miss is cheap. Too many false alarms would teach people to ignore the warning, so prices, dates and IMEIs are tested to stay quiet. Text is normalised first (full-width digits, "zero eight", the letter o for 0). A person makes any decision that has consequences.
- **Keywords to research:** `precision vs recall`, `false positive rate`, `text normalization`, `regular expression lookaround`, `catastrophic backtracking (ReDoS)`, `alert fatigue`, `disintermediation in marketplaces`
- **Interview angle:** "What the system does on a match decides how accurate it must be. Warn-only can guess; auto-ban can't."
