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

### One-time codes: HMAC, TTL and atomic checks
- **What it is:** 6-digit codes sent by email/SMS. Only 1,000,000 values exist, so a plain hash is reversible; a *keyed* hash (HMAC) with a server secret is not. Redis keys can expire on their own (TTL).
- **How Kova uses it:** `OtpService` stores `HMAC(purpose|subject|code)` and an attempt count under `otp:<purpose>:<subject>` for 10 minutes. A small Lua script reads, counts and compares in one atomic Redis step, so parallel guesses cannot exceed 5. Codes are sent in the request, never via the outbox, so they are never stored in plain text (ADR 0005). `SecretHasher` does the HMAC.
- **Keywords to research:** `HMAC`, `pepper`, `Redis TTL`, `Redis Lua scripting`, `atomicity`, `OTP brute force`
- **Interview angle:** "Codes live 10 minutes as keyed hashes in Redis; checking and counting attempts is a single atomic operation."

### TOTP two-factor codes
- **What it is:** Time-based One-Time Passwords (RFC 6238): the app and server share a secret; every 30 seconds both compute `HMAC-SHA1(secret, time step)` cut to 6 digits. This is what Google Authenticator shows.
- **How Kova uses it:** `Totp` implements it (tested against the RFC's own vectors in `TotpTest`). Admins get the secret once from `AdminCli`; it is stored encrypted. Login accepts the previous/current/next step for clock drift, and stores the last used step (`totp_last_step`) so a code cannot be replayed.
- **Keywords to research:** `TOTP`, `HOTP`, `RFC 6238`, `base32`, `otpauth URI`, `replay attack`, `2FA`
- **Interview angle:** "Admin sign-in needs a password and an authenticator code, and each code works once."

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

