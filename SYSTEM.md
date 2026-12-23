# Kova — System Specification

> **Kova** (sounds like "cover", as in *"we've got you covered"*) is a Nigerian online marketplace with escrow built in.
> Buyers pay into escrow, vendors ship, and money is released only when the buyer confirms or the timers run out.
> Pitch: **"Jiji without the scams."** Every transaction happens inside the app.

Repo: `https://github.com/malachi190/Kova_V2`
This file is the **single source of truth** for how Kova is built. Keep it updated with every feature.

---

## 0. Rules for Claude Code (read first)

1. **Build phase by phase** (see §23). Do not start a phase until the previous one is done: tests pass, docs are updated.
2. **Follow this document.** If something here is unclear, wrong, or blocks you, **stop and ask**. Do not silently deviate.
3. **You handle everything**, including infra (Docker Compose, CI/CD, VPS scripts). The app itself **never runs in a container**. It runs on the local JDK. Docker Compose is only for backing services.
4. **Keep `SYSTEM.md` up to date.** After each feature, update the relevant section and diagrams so this doc always matches the code.
5. **Write learning notes.** The owner is new to Java and Spring Boot. After any feature that uses a concept worth knowing (Spring, Java, databases, messaging, payments, infra), do two things:
   - Give a **📚 Learn** summary in chat: what was built, the concept used, and keywords to research.
   - Append the same content to **`NOTES.md`**, using the structure below. Skip routine work such as plain CRUD or trivial config.

   ```markdown
   ## Phase <n> · <Feature name>
   ### <Concept>
   - **What it is:** 2–3 lines, plain language.
   - **How Kova uses it:** what we did, with file/class references.
   - **Keywords to research:** `keyword one`, `keyword two`, …
   - **Interview angle:** one line on how to talk about it.
   ```
   `NOTES.md` keeps a table of contents at the top, grouped by phase.
6. **Record big decisions** as short ADRs in `docs/adr/NNNN-title.md` (context → decision → consequences).
7. Language: plain, technical, short. No filler.
8. **`INSTRUCTIONS.md` is the owner's prompt log.** Every prompt, answer and note arrives there. Read it; **never write to it**. Questions for the owner go in chat and are answered in that file.

---

## 1. Product overview

| Actor | How they join | What they do |
|---|---|---|
| **Buyer** | Passwordless: email + one-time code | Browse, buy, confirm delivery, open disputes, review (Phase 4), chat (Phase 5) |
| **Vendor** | Email + password + email OTP (phone stored, verified later), then KYC (BVN + bank) | List products, ship orders, manage wallet, withdraw |
| **Admin** | Seeded via CLI, TOTP 2FA required | Resolve disputes, approve large withdrawals, moderate, view audit logs |

One account can be **both buyer and vendor** ("Become a seller" adds a vendor profile).

**Core flow**
```
Buyer places order → pays via Paystack → money held in escrow (ledger)
→ vendor ships → buyer confirms (or auto-release after timers)
→ vendor wallet "Available" → vendor withdraws to bank
```

---

## 2. Tech stack

| Area | Choice |
|---|---|
| Language | **Java 25** (LTS) |
| Framework | **Spring Boot 4.1.3** (Spring Framework 7, Spring Security 7). Pinned to the latest patch of the stable 4.1 line; 4.2.0 is too new |
| Build | **Maven** (with wrapper `./mvnw`) |
| Architecture | **Modular monolith** + **Spring Modulith**, one jar, two roles: `api` and `worker` |
| Concurrency | **Virtual threads** enabled (`spring.threads.virtual.enabled=true`) |
| Boilerplate | Java **records** + **MapStruct**. **No Lombok** |
| Database | **PostgreSQL 18** (local) / **Neon** (prod) |
| Data access | **Spring Data JPA** for most modules. **JdbcClient** (plain SQL) for ledger and wallet |
| Migrations | **Flyway** |
| Messaging | **RabbitMQ** via **Spring AMQP** + transactional outbox |
| Cache / ephemeral | **Redis**: rate limits, OTPs, cache only. Never the source of truth |
| Scheduling | Spring `@Scheduled` + **ShedLock** (Postgres) |
| HTTP client | Spring `RestClient` + **Resilience4j** |
| Payments | **Paystack** |
| KYC | `KycProvider` interface: **EaseID, Dojah, Prembly** (trial all three) |
| Email / SMS | **Resend or Brevo** (`EmailSender`) / SMS **later** (Termii, see §24) |
| Object storage | **Cloudflare R2** (S3 API), used locally too (owner's `kova` bucket; keys in `backend/.env`). Listing photos only |
| Thumbnails | **Thumbnailator** + **TwelveMonkeys** ImageIO plugins (WebP, camera JPEGs), worker only |
| PDF | **OpenPDF** from HTML templates |
| Templates | **Thymeleaf** (emails and PDFs only) |
| API docs | **springdoc-openapi**, whose spec generates frontend TypeScript types |
| Frontend | **Next.js** (App Router, SSR) + Tailwind + shadcn/ui + TanStack Query, PWA |

---

## 3. Architecture

### 3.1 System diagram

```mermaid
flowchart LR
    subgraph Client
        WEB[Next.js PWA<br/>SSR + BFF routes<br/>Vercel]
    end

    subgraph VPS
        CADDY[Caddy<br/>HTTPS reverse proxy]
        API[Kova API<br/>Spring Boot · profile=api]
        WORKER[Kova Worker<br/>Spring Boot · profile=worker]
        MQ[(RabbitMQ)]
        REDIS[(Redis)]
    end

    subgraph Managed
        PG[(Neon Postgres<br/>source of truth)]
        R2[(Cloudflare R2<br/>images · receipts · backups)]
        GRAF[Grafana Cloud<br/>metrics · logs]
    end

    subgraph External
        PAY[Paystack<br/>checkout · webhooks · transfers · refunds]
        KYC[KYC provider<br/>BVN]
        MAIL[Email provider]
        SMS[Termii SMS]
    end

    WEB -->|REST JSON| CADDY --> API
    PAY -->|webhooks| CADDY
    API --> PG
    API --> REDIS
    API -->|presigned URLs| R2
    API --> PAY
    API --> KYC

    WORKER -->|outbox relay<br/>SKIP LOCKED| PG
    WORKER -->|publish| MQ
    MQ -->|consume| WORKER
    WORKER --> PAY
    WORKER --> MAIL
    WORKER --> SMS
    WORKER --> R2

    API -.metrics/logs.-> GRAF
    WORKER -.metrics/logs.-> GRAF
```

### 3.2 Processes

| Process | Role | Runs |
|---|---|---|
| **API** (`profile=api`) | HTTP endpoints, auth, business writes, receives Paystack webhooks (stores + 200) | Controllers, services |
| **Worker** (`profile=worker`) | Outbox relay, message consumers, scheduled jobs | Consumers, `@Scheduled` jobs |
| **CLI** (`profile=cli`) | One-off commands (e.g. `create-admin`), then exits. No web server | `AdminCli` |

Both run **the same jar**. Beans that belong to only one role use `@Profile("api")` or `@Profile("worker")`.

### 3.3 Golden rules

1. **Postgres is the only source of truth.** Queues trigger work and Redis speeds things up, but neither holds the truth.
2. **Money state changes** (order status, ledger entries, wallet balances) happen **only inside a DB transaction**.
3. **Every external effect is idempotent**: webhooks, consumers, transfers, refunds, scheduled actions.
4. **Modules reference each other by ID only.** No JPA relationships across modules. Modules talk through their `api` package or events.

---

## 4. Modules and code layout

```
com.kova
 ├─ shared         Money, IDs (UUIDv7 + public refs), errors, outbox, idempotency, time
 ├─ identity       users, roles, auth, OTP, refresh tokens, admin + TOTP
 ├─ vendor         vendor profile, onboarding, KYC (BVN), bank account, tier
 ├─ catalog        listings (minimal in Phase 2, full in Phase 3), stock
 ├─ orders         orders, state machine, timers, order events
 ├─ ledger         double-entry journal, accounts, balances
 ├─ wallet         vendor wallet view, withdrawals
 ├─ payments       Paystack client, checkout, webhooks, transfers, refunds
 ├─ disputes       disputes, evidence, admin resolution
 ├─ notifications  email, SMS, in-app, PDF receipts
 ├─ admin          admin endpoints, audit log, moderation
 ├─ marketplace    categories, search, storefronts, cart        (Phase 3)
 ├─ reviews        reviews, trust score, badge, reports about people
 └─ chat           conversations, messages, WebSocket           (Phase 5)
```

Each module has these packages:
```
<module>/
 ├─ api/             controllers, request/response DTOs (records), public interfaces for other modules
 ├─ application/     services, use cases, transactions
 ├─ domain/          entities, enums, value objects, domain rules
 └─ infrastructure/  repositories, external clients, message listeners
```

- Each module has a `package-info.java` with `@ApplicationModule`. Sub-packages are created when the module gets code.
- `shared` is an **open** module: any module may use it; it depends on no other module.
- A module's `api` package is exposed to other modules with `@NamedInterface("api")` in its `package-info.java`. Everything else is internal.
- Spring Modulith **`ApplicationModuleTest`** + a `verify()` test (`ModularityTests`) enforce module boundaries.
- Small in-process reactions use **Spring Modulith events** (`@ApplicationModuleListener`). Work that belongs in the worker goes through the **outbox → RabbitMQ**.

Repo layout:
```
Kova_V2/
 ├─ backend/              Spring Boot app (Maven)
 ├─ frontend/             Next.js app
 ├─ infra/
 │   ├─ compose.dev.yml   local services
 │   ├─ compose.prod.yml  prod services (Redis, RabbitMQ, Caddy)
 │   ├─ Caddyfile
 │   └─ systemd/          kova-api.service, kova-worker.service
 ├─ .github/workflows/    CI + CD
 ├─ docs/adr/
 ├─ docs/api/openapi.json  API contract (written by OpenApiSpecIT, frontend types come from it)
 ├─ SYSTEM.md
 ├─ NOTES.md
 └─ INSTRUCTIONS.md       owner's prompt log (owner writes, Claude reads)
```

---

## 5. Data and persistence

| Rule | Detail |
|---|---|
| Money | `BIGINT` **kobo** in the DB. A `Money` record in Java. **Never** `float`/`double` |
| IDs | **UUIDv7** primary keys + a **short public ref** for humans (e.g. `KV-7F3K9Q`) on orders, receipts and disputes |
| Time | `timestamptz`, stored in **UTC**. Converted to Africa/Lagos only in the UI and cron schedules |
| Concurrency | `@Version` **optimistic locking** on orders and listings. `SELECT … FOR UPDATE` on ledger balances |
| DB safety | Unique constraints (idempotency keys, Paystack refs/event IDs), `CHECK (amount > 0)`, FK within a module |
| Money tables | **Append-only.** No `UPDATE` or `DELETE` on journal entries. Corrections are new entries |
| Pooling | HikariCP, small pool (fits Neon free tier) |
| Migrations | Flyway, `db/migration/<module>/V<n>__<module>_description.sql`. Version numbers are **global** across folders (Flyway scans all subfolders). Hibernate `ddl-auto: validate` only |
| Search (Phase 3) | Postgres full-text (`tsvector` + GIN) + `pg_trgm` |
| Tests | Testcontainers (real Postgres) |

---

## 6. Async engine

```
API txn:  [business write] + [outbox row]  ── commit ──┐
                                                       ▼
Worker:   outbox relay (poll, FOR UPDATE SKIP LOCKED) ──► RabbitMQ ──► consumers
                                                                       (dedup via processed_messages)
```

| Decision | Detail |
|---|---|
| Broker | RabbitMQ, one topic exchange **`kova.events`**, one queue per consumer |
| Outbox | Own `outbox` table, written in the **same transaction** as the business change |
| Relay | Worker polls every ~1s, batches of 100, `FOR UPDATE SKIP LOCKED`, marks sent after publisher confirm |
| Consumer dedup | `processed_messages (consumer, message_id)` unique, checked in the consumer's transaction |
| Envelope | JSON: `eventId`, `type`, `version`, `occurredAt`, `payload` |
| Reliability | Publisher confirms, manual ack, prefetch ≈ 10 |
| Retries | 3 retries with backoff (10s → 1m → 5m) via retry queues → **DLQ**. Admin can view/replay DLQ |
| Paystack webhooks | API verifies signature → stores raw event (unique on Paystack event ID) → returns 200 → worker processes |

**Implementation (Phase 0, `com.kova.shared`)**

| Piece | Detail |
|---|---|
| `Outbox.publish(type, payload)` | Inserts into `outbox`. `Propagation.MANDATORY`: must run inside the business transaction. `type` (e.g. `order.paid`) is also the routing key |
| `OutboxRelay` | Worker only. `@Scheduled` every `kova.messaging.relay-interval` (1s). Publishes with `waitForConfirmsOrDie`, then sets `sent_at`. At-least-once |
| `ConsumerQueues.declare(consumer, …keys)` | Per consumer: `kova.<consumer>` (bound to `kova.events`), `kova.<consumer>.retry.{0,1,2}` (TTL 10s/1m/5m, dead-letter back to main), `kova.<consumer>.dlq`. Retry/DLQ reached via the default exchange |
| `ConsumerSupport.handle(consumer, msg, channel, handler)` | Dedup insert + handler in one transaction → ack. On failure: copy to next retry queue with `x-kova-attempt` / `x-kova-error` headers, or DLQ after 3 retries, then ack. Unreadable JSON → rejected → DLQ |
| Modulith events | `@ApplicationModuleListener` events are persisted in `event_publication` (JDBC registry, table from Flyway). Not externalized to RabbitMQ (ADR 0002) |

**Async work:** Paystack webhook processing, withdrawals (transfers), refunds, emails/SMS/PDF receipts, audit log, image thumbnails, trust score updates (Phase 4).

---

## 7. Scheduled jobs (worker)

Orders carry their own deadline columns. **Sweeper jobs** pick up due rows with `FOR UPDATE SKIP LOCKED` in batches of ~100, and **re-check state inside a transaction** before acting. ShedLock guarantees a single run across workers. Cron schedules use Africa/Lagos time.

| Job | Schedule | Action |
|---|---|---|
| Checkout expiry | every 1 min | `PENDING_PAYMENT` older than 30 min → `EXPIRED`, release stock |
| Ship deadline | every 1 min | `PAID` past `ship_by` → `SHIP_OVERDUE`, warn vendor (email; SMS later), notify buyer, `grace_until = ship_by + 24h` |
| Grace expiry | every 1 min | `SHIP_OVERDUE` past `grace_until` → `REFUNDING` |
| Auto-release | every 1 min | `DELIVERED` past `delivered_at + 24h`, or `SHIPPED` past `expected_by + 3 days`, no dispute → `COMPLETED` (§9.4; Phase 2: `SHIPPED` past `auto_release_at`) |
| Dispute response deadline | every 15 min | Vendor didn't respond within 48h → escalate to admin queue |
| Reminders | every 15 min | Vendor: "ship soon". Buyer: on the expected delivery date "Got it? Confirm or report"; 4h before the check window ends "Accept or report a problem" |
| Stuck withdrawals/refunds | every 10 min | Pending too long → query Paystack for the real status |
| Reconciliation | daily 02:00 | Ledger vs Paystack transactions/transfers + ledger invariants → alert on mismatch |
| Unread chats | every 1 min | A message unread for 3 min → one bell + email, once until the person reads the chat (§17) |
| Trust recount | daily 03:30 | Recount every seller's trust record, so orders older than 12 months stop counting (§16) |
| Cleanup | daily 03:00 | Refresh tokens expired > 1 day, `processed_messages` > 30 days, sent outbox rows > 7 days (OTPs expire by themselves in Redis) |
| Backup copy | weekly | `pg_dump` → R2 (extra copy beyond Neon's backups). **Deferred to Phase 5** with deployment: there is no production database yet |

**Implemented (Phase 2):** `WorkerSchedulingConfig` (`@EnableScheduling`, ShedLock 7 on JDBC with DB time, table `shedlock`). Jobs only run in the `worker` profile and only when `kova.jobs.enabled` (default true; `false` in tests, which call the job logic directly after moving timestamps with SQL).
- `orders.infrastructure.OrderJobs` → `OrderSweeper`: checkout expiry, ship deadline, grace expiry, auto-release (every `kova.jobs.sweep-interval`, 1 min); reminders (15 min); stuck refunds (10 min). Each picks ids, then locks **one order at a time** with `FOR UPDATE SKIP LOCKED` in its own transaction and re-checks the state, so a busy row is skipped, not waited on, and one bad order never blocks the batch.
- `wallet.infrastructure.WalletListeners.StuckWithdrawals` (10 min), `disputes.infrastructure.DisputeJobs` (response deadline, 15 min).
- **Escrow page** (owner request 2026-12-18), read-only, straight from the ledger: `GET /api/v1/admin/escrow` = held (all `VENDOR_PENDING`), available (`VENDOR_AVAILABLE`), processing (`WITHDRAWAL_PENDING`), paid out (successful withdrawals minus reversed ones), released, refunded from escrow, Kova fees, Paystack balance (`Ledger.escrowTotals`). `GET /api/v1/admin/escrow/sellers?filter=ALL|HELD|AVAILABLE|PROCESSING|PAID_OUT&q=` = one row per seller, largest first, 50 a page by cursor (`Ledger.sellerMoney`, store-name search via `VendorDirectory.idsByStoreName`). It aggregates on each request; if that gets slow at scale, keep per-seller totals in a table updated with each posting. Web: `/admin/escrow` (totals, money-flow line, sellers table with links to the seller's orders and withdrawals) and a summary strip on `/admin`. Admin accounts don't see the shopper *Orders* link or *Sell* in the header.
- `admin.infrastructure.NightlyJobs` → `admin.application.Reconciliation` at 02:00 Lagos, for the day that just closed: ledger self-checks (debits = credits, stored balances = their lines), Σ `VENDOR_PENDING` = `Orders.escrowTotal()`, and Paystack's `/transaction/totals` for the day = BUYER_PAID debits booked that day. Each run is a row in `reconciliation_runs` (`OK` / `MISMATCH` / `ERROR`); every problem is logged as `ALERT reconciliation …`. Admin: `GET /api/v1/admin/reconciliation`, `POST /api/v1/admin/reconciliation/run?day=`. A payment refunded without a sale (wrong amount) shows as a mismatch on purpose.
- `shared.maintenance.CleanupJob` at 03:00 Lagos runs every module's `Cleanup` bean (each module deletes only its own rows): `MessagingCleanup` (shared), `RefreshTokenCleanup` (identity).

---

## 8. Identity and auth

### 8.1 User model
```
users ──┬── vendor_profiles   store name, full name, phone, KYC status, tier, bank + Paystack recipient_code
        └── buyer_profiles    display name (built from email data at first login) + saved_addresses
roles: BUYER, VENDOR, ADMIN  (a user can hold several)
```

### 8.2 Auth

| Item | Decision |
|---|---|
| Framework | Spring Security 7, stateless |
| JWT | **OAuth2 Resource Server** + self-issued JWTs (`NimbusJwtEncoder`/`Decoder`). No hand-written JWT filter |
| Access token | 15 min, sent in the `Authorization` header |
| Refresh token | 30 days, **rotated** on use, stored **hashed**. **Reuse detection** revokes the whole session family. Held in an **httpOnly cookie** by the Next.js BFF |
| Vendor login | email + password (**Argon2id**), email OTP on signup. Phone sign-in comes with SMS (§24) |
| Buyer login | **Passwordless**: email → 6-digit code → logged in |
| OTP | 6 digits, **hashed in Redis**, 10-min TTL, max 5 attempts, rate limited. **Email only** for now; SMS later |
| Lockout | 5 failed logins → 15-min lock |
| Admin | **No public signup.** Created by CLI command. **TOTP 2FA required** |
| Authorization | `@PreAuthorize` for roles + **ownership checks** in services (a vendor touches only their own data) |

### 8.3 Vendor KYC and tiers
- KYC status: `UNVERIFIED → PENDING → VERIFIED / REJECTED`. **Must be `VERIFIED` before listing anything.**
- BVN verified through a `KycProvider` (EaseID / Dojah / Prembly). BVN stored **encrypted (AES-GCM)** and decrypted only when it has to be sent to the provider.
- Bank account resolved via Paystack. The account name must match the BVN name. A Paystack **transfer recipient** is created once and its `recipient_code` stored.
- Tier: `NEW` → `STANDARD` after **5 completed orders**.

### 8.4 Implementation (Phase 1)

**Endpoints** (all under `/api/v1`; errors are Problem Details with a `code`)

| Endpoint | Who | What |
|---|---|---|
| `POST /auth/vendor/signup` | public | email + phone + password → emails a code. Phone is stored **unverified**. Repeat to resend (unverified accounts only) |
| `POST /auth/vendor/signup/verify` | public | email + code → tokens. Roles `VENDOR` + `BUYER` |
| `POST /auth/login` | public | email + password → tokens. Not for admins |
| `POST /auth/buyer/code` · `/auth/buyer/verify` | public | passwordless buyer sign-in; account created on first use. Refused for password accounts (`PASSWORD_LOGIN_REQUIRED`) |
| `POST /auth/admin/login` | public | email + password + TOTP code |
| `POST /auth/refresh` · `/auth/logout` | public | rotate / revoke a refresh token family |
| `GET /me` · `POST /me/become-seller` | signed in | account; buyer → buyer + vendor (sets password + phone, returns new tokens) |
| `GET /vendor/banks` | public | banks for payout accounts |
| `GET/POST/PATCH /vendor/profile` | VENDOR | store name + legal name (locked once KYC is submitted) |
| `POST /vendor/kyc` | VENDOR | BVN + date of birth → `PENDING` (age ≥ 18) |
| `POST /vendor/bank-account` | VENDOR | payout account (needs KYC `VERIFIED`); name must match |
| `POST /vendor/bank-account/change-code` · `POST/DELETE /vendor/bank-account/change` | VENDOR | change the payout account (below) |
| `GET /admin/payout-changes` · `/{id}/approve` · `/{id}/reject` | ADMIN | review those changes |
| `PATCH /me` · `/me/addresses` (GET, POST, PUT, DELETE, `/{id}/default`) | signed in | display name; saved delivery addresses |
| `GET /admin/audit-log` | ADMIN | newest first, cursor pagination, filter by target |

**Changing a payout account (Phase 3, 2026-12-23), migration `V21__vendor_payout_changes.sql`:** new account + emailed code → the account's name must match the verified name (checked before the code is used up, so a typo doesn't cost a code) → an admin approves or declines with a reason. One open request per seller; the seller can cancel it. Withdrawals keep going to the **old account until approval**. The seller is emailed at every step, so a thief with the session can't do it quietly. Web: `/seller/settings`, `/admin/payout-changes`.

**Saved addresses (Phase 3, 2026-12-23), migration `V20__identity_saved_addresses.sql`:** up to 10 per person, always exactly one default; checkout starts with it. An order copies the address, so editing one later never changes an order.

**Security pieces**

| Piece | Detail |
|---|---|
| Tokens | ADR 0004. `JwtConfig` (HS256 encoder/decoder), `SecurityConfig` (stateless chain, URL role gates, CORS, Problem Details 401/403 via `ProblemAuthHandlers`), `TokenService` (rotation + reuse detection) |
| OTP | ADR 0005. `OtpService`: HMAC in Redis, Lua check-and-count, sent synchronously via `notifications.api.Notifier` |
| Passwords | `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`. Unknown users are checked against a dummy hash so timing reveals nothing |
| Lockout | `User.recordFailedLogin`: 5 failures → `locked_until = now + 15 min` (`ACCOUNT_LOCKED`, 423). Failures commit even though the request fails (`noRollbackFor = AuthException`) |
| Forgot password | Owner request 2026-12-18. `POST /auth/password/forgot` (rate limit `otp-send`) emails a `PASSWORD_RESET` code only to an active, non-admin account with a password, and gives every email the same 202 answer. `POST /auth/password/reset` (`otp-verify`) takes code + new password (≥10): sets it, lifts any lock, confirms the email, revokes **all** refresh tokens, audits `auth.password-reset` and publishes `identity.password-changed` (outbox, same transaction), then signs this device in. That event becomes a **"Your Kova password was changed"** security email (always sent) and a bell notice, with a *Reset your password* button in case it wasn't the owner. Admins reset by CLI (a new admin). Web: `/vendor/forgot-password`, linked from seller sign-in |
| Email retries | Owner bug report 2026-12-18 (4 copies of "Payment received"): one event emails several people, and a failure for one retried the event and re-sent to all. Now `notifications.infrastructure.SentEmails` records each sent email per recipient (`processed_messages`, key `notifications.email/<event type>/<userId>`, own transaction) and skips it on retry; an SMTP **5xx** refusal (`EmailRejectedException`, e.g. Resend's `550` for `example.com`) is logged and never retried. 4xx and connection errors still retry |
| Admin | `AdminCli` (profile `cli`; shortcut `./mvnw -q -Pcreate-admin`): `create-admin [--email=…]` (asks when left out) prints a generated password and TOTP secret once. TOTP (RFC 6238, `Totp`) accepts ±1 step and never the same step twice (`users.totp_last_step`). Secret stored AES-GCM encrypted |
| Encryption | `FieldEncryptor`: AES-256-GCM, random IV, context bound as AAD (`vendor.bvn`, `identity.totp`) |
| Hashing | `SecretHasher`: HMAC-SHA256 with `kova.security.hashing-key` for OTPs and refresh tokens |
| Secrets | `KOVA_JWT_SECRET`, `KOVA_ENCRYPTION_KEY`, `KOVA_HASHING_KEY` (base64, ≥ 32 bytes). Dev values in `application-local.yml`, test values in `application-test.yml` |

**Vendor onboarding**

```mermaid
sequenceDiagram
    participant V as Vendor (browser)
    participant API as API
    participant DB as Postgres
    participant W as Worker
    participant K as KycProvider
    V->>API: POST /vendor/kyc {bvn, dateOfBirth}
    API->>DB: BVN encrypted, kyc_status=PENDING + outbox vendor.kyc-submitted (one txn)
    API-->>V: 202 PENDING
    W->>DB: relay publishes event
    W->>K: verifyBvn (simulated today)
    W->>DB: VERIFIED / REJECTED + outbox vendor.kyc-verified|rejected + audit
    W-->>V: email (notifications.vendor-kyc)
    V->>API: GET /vendor/profile (polls every 3 s while PENDING)
```

- Provider down → `KycProviderUnavailableException` → retries 10s/1m/5m → DLQ; status stays `PENDING`.
- Bank account: resolved and matched **in the request** (`NameMatcher`: first and last name as whole words, any order, accents/case ignored), then a transfer recipient is created. A verified account changes only through a reviewed request (§8, V21).
- Providers are interfaces chosen by config (ADR 0006). The simulators **accept any 11-digit BVN and any 10-digit account number** (account name = the vendor's own name), so made-up numbers work while testing (owner decision 2026-12-16). With `kova.kyc.simulated-failures` / `kova.banking.simulated-failures` = `true` (only in `application-test.yml`) the last digit decides instead:

| Simulator | `…0` | `…9` | `…8` | other |
|---|---|---|---|---|
| KYC (`kova.kyc.provider=simulated`), BVN | `NOT_FOUND` → REJECTED | `NO_MATCH` → REJECTED | provider down → retries → DLQ | `MATCH` → VERIFIED |
| Banking (`kova.banking.provider=simulated`), account no. | not found | name of someone else | | vendor's own name (surname first) |

---

## 9. Orders and escrow

### 9.1 Ordering
- **Phase 2:** "Buy now", meaning 1 listing and 1 order.
- **Phase 3 (built 2026-12-23, ADR 0010):** cart. One payment (a `checkout`) creates **one order per vendor**. Each order has its own escrow, service fee, delivery and disputes.
  - **Cart:** `cart_items` holds only listing ids and quantities (≤ 30 lines, 1 to 10 each), per signed-in user, so it follows them between devices. Prices and stock are always read live; **nothing is reserved until checkout**. `GET /api/v1/cart` groups lines by seller and says what's wrong (sold out, seller limits).
  - **Checkout:** `POST /api/v1/cart/checkout` with the address and the `totalKobo` the buyer was shown; a different total → `CART_CHANGED`. All orders are placed or none.
  - `orders.checkout_id` is the **Paystack reference**, shared by the orders of one payment (the order's own id for *Buy now* and one-seller carts). `order_items` holds the lines; `orders` keeps a summary title ("Jacket + 2 more").
  - Paystack's one fee is split across the orders by total, to the exact kobo (`domain.Split`).
  - Before payment, cancelling or expiry closes the **whole** checkout. After payment each order lives alone: its cancel or refund is a **partial refund** of the one Paystack payment (checked in test mode 2026-12-23), marked with the order number so it is never sent twice.
  - Wrong amount received → every order of the checkout is held, and one admin decision refunds all of it.
  - `GET /api/v1/checkouts/{id}`, `POST …/pay`, `POST …/verify-payment`.
- **Stock reservation** on order placement, using an atomic update:
  `UPDATE listings SET stock = stock - :q WHERE id = :id AND stock >= :q` (0 rows → out of stock).
  Stock is returned on expiry or cancel before shipping. It is **not** auto-restocked after shipping.
- The listing's price, title and delivery window are **copied onto the order** at placement (snapshot).

### 9.2 State machine

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT
    PENDING_PAYMENT --> PAID: payment verified
    PENDING_PAYMENT --> EXPIRED: 30 min, no payment
    PENDING_PAYMENT --> CANCELLED: buyer cancels
    EXPIRED --> PAID: late payment and stock available
    EXPIRED --> REFUNDING: late payment, no stock

    PAID --> SHIPPED: vendor marks shipped
    PAID --> SHIP_OVERDUE: past ship_by
    PAID --> REFUNDING: buyer or vendor cancels

    SHIP_OVERDUE --> SHIPPED: vendor ships within 24h grace
    SHIP_OVERDUE --> REFUNDING: grace expired

    SHIPPED --> DELIVERED: delivery code entered / buyer taps "I've received it"
    SHIPPED --> DISPUTED: buyer opens dispute (incl. not received)
    SHIPPED --> COMPLETED: no delivery confirmation, expected_by + 3 days, no dispute

    DELIVERED --> COMPLETED: buyer accepts / 24h check window ends
    DELIVERED --> DISPUTED: buyer reports a problem within 24h (not "not received")

    DISPUTED --> COMPLETED: admin releases
    DISPUTED --> REFUNDING: admin refunds

    REFUNDING --> REFUNDED: Paystack refund confirmed
    COMPLETED --> [*]
    REFUNDED --> [*]
```

| Rule | Detail |
|---|---|
| Implementation | Enum + allowed-transitions map + a single `transition(order, target, actor, reason)` method. **No Spring Statemachine** |
| Each transition | One transaction: `@Version` check → update → `order_events` row (history) → outbox event → ledger entry if money moves |
| Timers | `ship_by = paid_at + delivery_window` · on delivery: `release_at = delivered_at + 24h` · no delivery confirmation: `release_at = expected_by + 3 days` (Phase 3 delivery rules, §9.4; Phase 2 used `max(ship_by, shipped_at) + 48h`) |
| Disputes | From `SHIPPED` (any reason) or `DELIVERED` (within the 24h window; not "not received"). Release paused while `DISPUTED` |
| Amount check | Paystack amount must **exactly equal** `price + service_fee`. Otherwise the order **stays `PENDING_PAYMENT`** with `payment_flag = AMOUNT_MISMATCH` and goes to the admin queue. The checkout expiry job skips flagged orders. No ledger entry until an admin resolves it |
| Late payment | Paystack confirms after expiry → revive to `PAID` if stock can be reserved, else `REFUNDING` |

**Implemented (Phase 2), `com.kova.orders`:** migration `V8__orders.sql` (`orders` with the listing snapshot, fee quote + `fee_version`, timers, refund fields, delivery address, `payment_flag`; `order_events` append-only history).
- `domain.Order` owns every transition (`moveTo` checks `OrderStatus.ALLOWED`); `OrderService` locks the row (`SELECT … FOR UPDATE`), applies the change, writes `order_events`, the outbox event and the ledger entry in **one transaction**. Paystack is called **outside** transactions.
- Placing an order: rate limit `checkout`, can't buy your own listing (`OWN_LISTING`), new-seller limits (§11.2) under a per-vendor advisory lock, stock reserved atomically, delivery address required. `ship_by` counts from **payment**, not order time.
- Payment: `POST /orders/{id}/checkout` → Paystack initialize (reference = order ref, amount = server quote). `charge.success` webhook **and** the return page's `verify-payment` both call Verify Transaction; whichever comes first marks `PAID` (the other is a no-op). Amount ≠ quote → `payment_flag = AMOUNT_MISMATCH`, admin queue (`/admin/orders/held-payments`), refunded from there.
- Refunds (`RefundService`): order → `REFUNDING`, event `order.refund-requested`, worker calls Paystack Refund (idempotent: checks existing refunds first), `refund.processed` webhook or the stuck-refund job's status check → ledger refund entry + `REFUNDED`. A failed refund → `REFUND_FAILED` alert, admin can retry.
- Who refunds what (§11.3): buyer or seller cancel, and a dispute lost by the seller → price only; missed ship date, or a late payment with no stock left → full amount minus Paystack's fee.
- APIs: `/api/v1/orders` (buyer: quote, place, list, get, checkout, verify-payment, cancel, confirm), `/api/v1/vendor/orders` (seller: list, summary, ship, cancel), `/api/v1/admin/orders` (list by status, one order with the buyer's email + Paystack fee + history, held payments, refund held payment, retry refund). **Paged and searched in the database** (owner, 2026-12-18: no "newest 200" cap): `orders.application.OrderLists` + `infrastructure.OrderSearch`, 50 a page (≤ 100), newest first by `(created_at, id)` cursor; `q` matches order number, item title and delivery name (`ILIKE`, trigram indexes, `V15__orders_paging_search.sql`), plus for admins a buyer's exact email (`UserDirectory.findByEmail`) and part of a store name (`VendorDirectory.idsByStoreName`). Same for `GET /api/v1/vendor/orders` (own orders; no email or store search). The buyer list stays one page of 100 for now. Web: `/admin/orders` and `/seller/orders` share `OrderBrowser` (server search, status tabs, Load more) and `/admin/orders/[id]` (money, people, delivery, history), added 2026-12-18 after the owner couldn't find an order in admin. The seller sees the delivery address only after payment.

### 9.4 Delivery confirmation (Phase 3, owner decision 2026-12-18) · built

**Why:** in Phase 2 "shipped" is the seller's word and nothing proves delivery, so money moves on timers and "not received" disputes are one word against another. Money should move on **proof of delivery**: fast for honest sellers, and a buyer who received the item can't credibly claim otherwise.

**Flow:** Paid → seller ships → **Delivered** (proof) → **24h check window** → Completed (money to the seller's Available balance).
- **Shipping:** the seller marks the order shipped with how it travels (own rider, courier with name + tracking number, or park waybill with waybill number) and an **expected delivery date** (at most 7 days ahead). That date drives buyer reminders and the fallback below.
- **Delivery code (main proof):** at payment the buyer gets a **6-digit code** on their order page: *"Give it to the rider only once the item is in your hands. Kova will never ask you for it."* The "order shipped" email points to it but doesn't contain it (emails get forwarded and stay in inboxes; in-app notifications are stored as text). Stored encrypted with the order id bound in (`FieldEncryptor`, context `orders.delivery-code:<id>`), compared in constant time, shown only to the buyer and only until delivery. Orders paid before this existed get a code when they ship.
  - **Rider link** (no courier accounts or app): when the order ships, the seller gets a private link (`/deliver/<token>`, 32 random bytes, stored hashed, dead once the order leaves `SHIPPED`) to send their rider, e.g. on WhatsApp. It opens on any phone, shows the order number, item and delivery area, and asks for the buyer's code. The seller can also enter the code from their own dashboard.
  - **Brute force:** 5 wrong codes lock code entry for that order (seller and admin alerted; the buyer can still tap "I've received it"; an admin can unlock). The link and code-entry endpoint are rate-limited per IP.
  - **Evidence:** who entered the code (rider link or seller), when, IP and device are kept on the order history for disputes.
- **Buyer taps "I've received it"** (for couriers and waybills without a rider link) → `DELIVERED` too.
- **Courier tracking** (GIG, Sendbox and similar webhooks) → `DELIVERED` automatically: **later**, not Phase 3.
- **24h check window:** the buyer can **Accept** (money releases at once) or **report a problem** with photos (`NOT_AS_DESCRIBED`, `DAMAGED`, `FAKE`). After 24h with no dispute, the money releases. Once delivery is confirmed, `NOT_RECEIVED` is not offered.
- **Safety nets:** not shipped by `ship_by` + 24h grace → automatic refund (unchanged). Shipped but never confirmed → the buyer is asked on the expected date; if they neither confirm nor dispute by **expected date + 3 days**, the money releases to the seller (a silent buyer can't hold it forever).
- **Money:** no new ledger account. The money stays held (`VENDOR_PENDING`) through the window and moves to `VENDOR_AVAILABLE` on `COMPLETED`, as today. The seller sees "Delivered · releasing in 23h". ("Processing" keeps meaning withdrawals on the way to a bank.)
- **Orders already shipped** when this goes live keep their old release time.

**Implemented (2026-12-18):** migration `V17__orders_delivery.sql` (status `DELIVERED`; `ship_method`, `carrier`, `tracking_number`, `expected_by`, `delivered_at`, `delivered_via` (`RIDER_LINK` / `SELLER` / `BUYER`), `delivery_code_encrypted`, `code_attempts`, `code_locked_at`, `rider_token_hash`, `check_reminder_at`). `auto_release_at` stays the single "money releases at" time.
- `orders.application.DeliveryService` (ship, rider links, code entry, buyer's "received", admin unlock) and `DeliveryCodes` (code generation/encryption, rider tokens: 32 random bytes, only the SHA-256 is stored, so the link is shown to the seller **once**; "New rider link" replaces it). A wrong code is counted even though the request fails (`noRollbackFor`). Code entry and the "I've received it" tap record who, how, IP and device in `order_events`.
- Settings (`kova.orders`): `check-window` 24h, `unconfirmed-release` 3d, `max-transit` 7d, `check-reminder-before` 4h. Rate limits per IP: `delivery-link` 60/10 min, `delivery-code` 10/10 min.
- APIs: seller `POST /vendor/orders/{id}/ship` (method, carrier, trackingNumber, expectedBy, trackingNote; all optional for old clients: own rider, 2 days), `/{id}/rider-link`, `/{id}/delivery-code`; public `GET /api/v1/deliveries/{token}` (order number, item, store, buyer's **first name**, city and state only) and `POST /{token}/confirm`; buyer `POST /orders/{id}/received`, `/{id}/confirm` (= accept, from `SHIPPED` or `DELIVERED`); admin `POST /admin/orders/{id}/unlock-delivery-code` (audit-logged). Order views carry `shipping` (`code` for the buyer only).
- Events `order.delivered`, `order.check-reminder`, `order.delivery-code-locked` (buyer gets a security notice; seller told; `ALERT` logged).
- Web: buyer code card, "I've received it", check-window banner, Accept / Report a problem (no "not received" once delivered); seller shipping form (my rider / courier / waybill, expected date), rider link with Copy and WhatsApp, code entry; rider page `/deliver/[token]` (no sign-in, not indexed); admin delivery facts and unlock; "Delivered" tabs.

---

## 10. Ledger and wallet

### 10.1 Accounts

| Account | Scope | Meaning |
|---|---|---|
| `PAYSTACK_CLEARING` | platform | Money held in Kova's Paystack balance |
| `VENDOR_PENDING` | per vendor | Paid orders still in escrow (wallet: **Pending**) |
| `VENDOR_AVAILABLE` | per vendor | Released money (wallet: **Available**) |
| `WITHDRAWAL_PENDING` | per vendor | Withdrawal in progress (wallet: **Processing**) |
| `PLATFORM_FEE_REVENUE` | platform | Kova's fee |
| `PAYOUT_FEE_RESERVE` | platform | The ₦100 per order that covers transfer fees + stamp duty |
| `PROVIDER_FEE_EXPENSE` | platform | Paystack collection fees |

### 10.2 Journal entries

*P = price, F = Kova fee, R = ₦100 payout reserve, C = Paystack collection fee, W = withdrawal amount, T = transfer fee + stamp duty*

| Event | Debit | Credit |
|---|---|---|
| Buyer pays | Clearing (P+F+R−C), Provider fee expense (C) | Vendor pending (P), Fee revenue (F), Payout reserve (R) |
| Release | Vendor pending (P) | Vendor available (P) |
| Withdrawal requested | Vendor available (W) | Withdrawal pending (W) |
| Withdrawal success | Withdrawal pending (W), Payout reserve (T) | Clearing (W+T) |
| Withdrawal failed/reversed | Withdrawal pending (W) | Vendor available (W) |
| Refund, price only (§11.3) | Vendor pending (P) | Clearing (P) |
| Refund, full minus Paystack fee (§11.3) | Vendor pending (P), Fee revenue (F), Payout reserve (R) | Clearing (P+F+R−C), Provider fee expense (C) |

**When refunds are posted:** the order moves to `REFUNDING` and the refund is requested from Paystack, but **no ledger entry is written yet**. The refund entry is posted only when Paystack confirms (`refund.processed` webhook), in the same transaction that moves the order to `REFUNDED`. If the refund fails, nothing has to be reversed.

### 10.3 Ledger rules
- Tables: `ledger_accounts`, `journal_entries` (id, type, reference, idempotency_key **unique**, created_at), `journal_lines` (entry_id, account_id, debit, credit), `account_balances`.
- **Lines of an entry must sum to zero**, enforced in code **and** by a deferred Postgres constraint trigger.
- Append-only. Balances updated in the same transaction with `SELECT … FOR UPDATE`.
- Implemented with **JdbcClient** (explicit SQL), not JPA.
- **Invariants** (checked daily): Σ `VENDOR_PENDING` = Σ prices of orders in `PAID / SHIP_OVERDUE / SHIPPED / DISPUTED / REFUNDING`. No balance is ever negative.

**Implemented (Phase 2), `com.kova.ledger`:** migration `V5__ledger.sql`; `ledger.api.Ledger` (`post`, `balance`, `statement`, and for reconciliation `total`, `debited`, `invariantProblems`) implemented by `LedgerService` on `JdbcClient`.
- Each account type has a **normal side** (debit: `PAYSTACK_CLEARING`, `PROVIDER_FEE_EXPENSE`; credit: the rest). `account_balances.balance` is kept on that side with `CHECK (balance >= 0)`.
- `post` runs in the caller's transaction (`MANDATORY`): insert entry (`ON CONFLICT (idempotency_key) DO NOTHING` → `DUPLICATE`), create accounts on first use, lock balances `FOR UPDATE` **in account-id order** (no deadlocks), refuse with `InsufficientBalanceException` if any would go negative, insert lines, update balances.
- DB guards: deferred constraint trigger `journal_lines_balanced` (≥ 2 lines, debit = credit at COMMIT), append-only triggers on `journal_entries` / `journal_lines`, one-sided lines (`CHECK`).
- `LedgerEntries` builds every §10.2 entry (idempotency keys `buyer-paid:<order>`, `release:<order>`, `refund:<order>`, `withdrawal-requested|succeeded|failed:<id>`), so callers never pick sides by hand.
- `orders.domain.FeeCalculator` (§11.1): integer kobo, `ceilDiv` to whole naira, `VERSION = 1`. jqwik properties: whole naira, ≥ ₦200, never below the exact rate, monotonic.

### 10.4 Withdrawals
`Available → Withdrawal pending → Paystack transfer → success ✓ / failed → back to Available`
- Minimum **₦1,000**. **OTP required.** Only to the **verified bank account**.
- **One withdrawal in progress** per vendor at a time. Idempotency key per request.
- Withdrawals **over ₦500,000 need admin approval**.
- Transfer reference = withdrawal ID. Paystack transfer OTP is **disabled** on the account.

**Implemented (Phase 2), `com.kova.wallet`:** migration `V10__wallet_withdrawals.sql` (one open withdrawal per vendor = partial unique index; `(vendor_id, idempotency_key)` unique).
- `POST /api/v1/vendor/wallet/withdrawals/code` emails a code (`identity.api.ConfirmationCodes`, purpose `WITHDRAWAL`); `POST /api/v1/vendor/wallet/withdrawals` needs the code and an `Idempotency-Key` header (same key → same withdrawal back). Ledger `WITHDRAWAL_REQUESTED` is posted with the row, so the money leaves Available at once.
- ≤ ₦500,000 → `QUEUED` → worker sends the transfer (`PayoutGateway`); above → `AWAITING_APPROVAL` (`/api/v1/admin/withdrawals`, approve / reject).
- `transfer.success|failed|reversed` webhooks and the stuck job settle it: success posts the cost (§11.1 transfer fee + stamp duty) from the payout reserve (and from fee revenue if the reserve is short); failure/reversal returns the money to Available.
- `GET /api/v1/vendor/wallet` (pending / available / processing, payout account), `/statement` (ledger movements).
- Payouts are **simulated** locally (`KOVA_PAYOUTS_PROVIDER=simulated`): Paystack test mode can't transfer without a funded balance. `paystack` switches to real transfers.

---

## 11. Fees, limits and policies

### 11.1 Service fee (paid by the buyer, shown as **one line**)
```
Kova fee   = 5% of the first ₦10,000 + 3.5% of the amount above ₦10,000
             minimum ₦200, rounded UP to the whole naira
Service fee = Kova fee + ₦100 (payout reserve)
Buyer pays  = price + service fee      → vendor receives the full price
```
Example: ₦25,000 item → Kova fee ₦1,025 + ₦100 = **₦1,125** → buyer pays **₦26,125**.
- Pure `FeeCalculator` class. The fee is **snapshotted on the order** with a `fee_version`.
- Kova pays Paystack's collection fee (1.5% + ₦100, capped at ₦2,000; the ₦100 is waived under ₦2,500) and transfer fees (₦10/₦25/₦50 + ₦50 stamp duty on ≥ ₦10,000) out of the service fee.

### 11.2 New vendor limits (tier `NEW`, until 5 completed orders)
- Max **₦100,000 per order**.
- Max **₦300,000** in pending escrow + unpaid orders at once. Checked at order placement.

### 11.3 Policies (go in the Terms)
- **Refund rule: who is at fault decides the fee.**
  - **Kova's side at fault** (late payment with no stock left; vendor missed the ship deadline + grace): the buyer gets **everything back except Paystack's collection fee** (`total paid − C`). Kova keeps no fee.
  - **Any other refund** (buyer cancels after paying, vendor cancels, admin refunds a dispute): **price only**. Kova keeps the service fee, which also covers Paystack's fee.
- Disputes end in **full release or full refund**. No partial splits.
- Missed ship deadline → **24h grace** → automatic refund.
- Money releases on proof of delivery: **24h after delivery is confirmed** (delivery code or the buyer's tap), at once if the buyer accepts, or **3 days after the expected delivery date** if delivery is never confirmed and there's no dispute (§9.4).
- All transactions must happen inside Kova.

---

## 12. Paystack integration

| Area | Decision |
|---|---|
| Checkout | Server calculates the amount and initializes the transaction. **Reference = checkout ID** (`orders.checkout_id`, §9.1; retry-safe). Channels: bank transfer (primary), card, USSD |
| Confirmation | **Never trust the redirect.** `PAID` only after webhook `charge.success` **+** the Verify Transaction API |
| Webhooks | Verify `x-paystack-signature` (HMAC-SHA512 with secret key) → insert raw event (unique event ID) → 200 → worker processes. Events: `charge.success`, `transfer.success`, `transfer.failed`, `transfer.reversed`, `refund.processed`, `refund.failed` |
| Transfers | Recipient created at bank verification. `POST /transfer` with reference = withdrawal ID. Stuck job uses Verify Transfer |
| Refunds | Refund API on the original transaction (all or part of it, §9.1), confirmed by webhook |
| Bank check | Resolve Account Number API, name must match BVN |
| Client | `RestClient`, connect/read timeouts, Resilience4j retry **only on safe/idempotent calls**, circuit breaker |
| Config | Test keys locally. Live keys only in prod env. **Check settlement settings** so funds stay in the Paystack balance for transfers |
| Tests | **WireMock** fakes Paystack, including signed webhook payloads |

**Implemented (Phase 2), `com.kova.payments`:** `PaymentGateway` / `PayoutGateway` (module API) with two implementations each: `PaystackClient` (RestClient on the JDK HTTP client, 5 s connect / 20 s read; 5xx and I/O errors → `PaymentProviderException`, a 503 `PAYMENT_PROVIDER_UNAVAILABLE` to the user) and simulators for tests. Chosen by `kova.payments.provider` / `payout-provider` (`paystack` | `simulated`).
- Webhook `POST /api/v1/payments/paystack/webhook`: HMAC-SHA512 of the raw body with the **secret key** (Paystack has no separate webhook secret) → 401 if wrong; stored in `payment_webhook_events` (dedup key `event:data.id:status`), outbox event (`payment.charge-succeeded`, `payment.transfer-updated`, `payment.refund-updated`), 200. Workers then **re-ask Paystack** for the real status; the webhook body is only a hint.
- No retry library: retries come from RabbitMQ redelivery and the stuck jobs, which only make idempotent calls (verify, status, refund-after-check).
- Tests: `PaystackClientTest` (WireMock), integration tests on the simulator.

---

## 13. Disputes and refunds

- Opened by the buyer from the order page while `SHIPPED`, or while `DELIVERED` within the 24h check window (§9.4).
- Reason: `NOT_RECEIVED` (only before delivery is confirmed), `NOT_AS_DESCRIBED`, `DAMAGED`, `FAKE`. Text note + up to **5 images** (R2). Admins see the delivery evidence (who entered the code, when).
- The order goes to `DISPUTED` and auto-release is paused. The **vendor has 48h** to respond (text + images).
- **Admin decides: full release or full refund.** Target resolution: **72h**. Decision and reason are audit-logged.
- Returns are not tracked in v1.
- Buyers with many lost disputes, and vendors with many lost disputes, are flagged for review: the **3rd lost dispute in 12 months** puts them in the admin *People* queue (§16).

**Implemented (Phase 2), `com.kova.disputes`:** migration `V11__disputes.sql` (`disputes`, one per order; `dispute_evidence`).
- Buyer: `POST /api/v1/disputes/photos/uploads` (presigned R2 upload under `disputes/<orderId>/`), `POST /api/v1/disputes` (reason, note, photo keys) → `Orders.openDispute` (order → `DISPUTED`, release paused). `GET /api/v1/orders/{id}/dispute`.
- Seller: `GET /api/v1/vendor/disputes`, `POST /api/v1/vendor/disputes/{id}/response` within 48 h (`RESPONSE_CLOSED` after). Late → `DisputeJobs` escalates to `AWAITING_ADMIN`.
- Admin: `GET /api/v1/admin/disputes?status=`, `/{id}` (both sides' evidence + how many disputes each side lost before), `POST /{id}/resolve` (`RELEASE` or `REFUND` + reason, audit-logged) → `Orders.resolveDispute`.

---

## 14. Notifications

- `notifications` module consumes events from RabbitMQ.
- **Email:** `EmailSender` (Resend or Brevo) with Thymeleaf templates. **Mailpit** locally.
- **SMS (later, owner decision 2026-12-16):** `SmsSender` (Termii) for OTPs, phone verification and critical alerts. Until then everything goes by email.
- **In-app:** `notifications` table + unread count (bell icon).
- **PDF receipt** after payment: the email has a "Download receipt" button; the PDF is generated from the order when it is clicked (OpenPDF from an HTML template). **Not stored** (owner decision 2026-12-17).

**Implemented (Phase 1):** `shared.notify.Notifier` (implemented here; in `shared` so identity does not depend on notifications) for codes sent during the request (ADR 0005); `SmtpEmailSender`; worker consumer `notifications.vendor-kyc` emails KYC results (`kyc-verified` / `kyc-rejected`, with a link back to `/vendor/onboarding`).

**Email templates: React Email → Thymeleaf.** Designed in `emails/` (React Email 6, `pnpm dev` = live preview on :3001 with sample data). `pnpm export` renders each component to `backend/src/main/resources/templates/email/<name>.html`, which `EmailTemplates` fills at send time: text placeholders are Thymeleaf inline expressions (`[[${code}]]`, escaped), links are written `href="${x}"` and rewritten to `th:href`. The generated HTML is committed (the backend never runs Node); CI fails if it is stale. Layout: forest header with the logo, white card, footer with why you got it. The logo (`resources/email/kova-logo.png`, 2×) is attached inline as `cid:kova-logo`, so it shows without remote images. System fonts only (web fonts don't load in Gmail/Outlook). Templates: `otp`, `kyc-verified`, `kyc-rejected`.

**Implemented (Phase 2):**
- `application.ActivityMessages` decides who hears what for each order, wallet and dispute event (buyer, seller or both; bell only, or bell + email). Two worker consumers read the same events: `notifications.in-app` (bell rows) and `notifications.email`, so a slow email provider never delays the bell.
- Migration `V12__notifications.sql`. API `/api/v1/notifications` (latest 50 + unread count), `/unread-count`, `POST /read` (ids, or none = all).
- One email template, `notice` (pill, title, message, a table of rows, button, optional second link). The export turns `data-th-each` / `data-th-if` into `th:each` / `th:if`.
- **PDF receipt:** `GET /api/v1/orders/{id}/receipt` (buyer or seller, once paid). Thymeleaf fills `templates/pdf/receipt.html` (XHTML), Flying Saucer + OpenPDF render it. Amounts print as `NGN` (the built-in PDF fonts have no ₦). The payment email links to the web app's `/orders/{id}/receipt`, which fetches it with the user's session.

---

## 15. Marketplace (Phase 3)

| Area | Decision |
|---|---|
| Listing | title, description, price, stock, category, condition, delivery window (days), state/city, ≤ 6 images. Status: `DRAFT / ACTIVE / PAUSED / SOLD_OUT / REMOVED` |
| Categories | Admin-managed tree, **two levels** (category → subcategory). **Done** (Phase 3, V16) |
| Images | Presigned upload URLs to R2. Worker makes thumbnails. Max size and type checked. **Done** (Phase 3, V18) |
| Search | Postgres full-text (`tsvector`, GIN) + `pg_trgm` for typos. Filters: price, category, location. **Done early in Phase 2**, cursor "Load more" everywhere (`shared.web.Cursor`) |
| Storefront | Public vendor page: listings, completed order count. **Done** (Phase 3). Rating, badge and reviews: §16 |
| Moderation | Report listing → admin review → remove. Banned-words list on create/update. **Done** (Phase 3, V18) |
| Cart | One payment → one order per vendor. **Done** (Phase 3, V19, §9.1) |
| Buyer profile | Name, addresses, order history. **Done** (Phase 3, V20, §8) |

**Implemented early (Phase 2), `com.kova.catalog`:** migration `V6__catalog_listings.sql` (`listings`, `listing_images`). Categories, search and thumbnails came later (below).
- Seller (`/api/v1/vendor/listings`): create as draft, edit, add up to 6 photos, set cover, publish, pause, delete. **Publish needs** a verified seller (`KYC_REQUIRED`), a payout account (`PAYOUT_ACCOUNT_REQUIRED`) and at least one photo (`PHOTO_REQUIRED`).
- Photos: `POST …/{id}/photos/uploads` returns a presigned R2 `PUT` URL (10 min, key `listings/<id>/<uuid>.<ext>`); the browser uploads straight to R2; `POST …/{id}/photos` with the key, after which the server `HEAD`s the object and checks type (jpeg/png/webp) and size (≤ 5 MB). Served from the bucket's public URL.
- Public (`/api/v1/listings`): newest first with a cursor (`publishedAt|id`, base64url), and one listing (drafts only to their owner). Everyone, sellers included, can browse and buy; you can't buy your own listing.
- Stock: `catalog.api.Catalog.reserve/release` (atomic `UPDATE … WHERE stock >= :q`); a listing hits `SOLD_OUT` at 0 and goes back to `ACTIVE` when stock returns.
- Storage: `shared.storage.ObjectStorage`, `r2` (AWS SDK S3 v2, path-style, region `auto`) or `simulated` (tests), by `kova.storage.provider`.

**Search and categories (pulled forward from Phase 3, owner request 2026-12-17):** migration `V14__catalog_categories_search.sql`.
- Categories: originally a fixed list of 12; replaced by the admin-managed tree in Phase 3 (below).
- `GET /api/v1/listings/search`: words, category, price range, condition, state; sort `RELEVANCE | NEWEST | PRICE_LOW | PRICE_HIGH`; 24 a page, **"Load more" with no page cap** (owner, 2026-12-18): `nextCursor` (null on the last page), `total` on the first page only. Newest/price sorts page by keyset (sold-out flag, sort key, id); Best match by offset inside the cursor, since its score isn't stored. A cursor from another sort is `BAD_CURSOR`. `ListingSearch` (JdbcClient) builds the WHERE from the given filters with bound parameters.
- Words match by **full text** (`search_vector`, a generated `tsvector`: title weight A, description B; `websearch_to_tsquery`) **or** by **trigram word similarity** to the title (`pg_trgm`, `<%`, threshold 0.4 set per transaction) so missing letters still match ("jaket" → jacket). Swapped letters score lower and may be missed. Relevance = `ts_rank` + `word_similarity`; sold-out listings sort last.
- `GET /api/v1/listings/categories`: every category with its count of listings for sale (home page tiles).

**Category tree (Phase 3, owner decision 2026-12-18: two levels):** migration `V16__catalog_category_tree.sql`.
- Table `categories` (`parent_id`, `slug` unique, `name`, `icon` (top level only), `position`, `hidden`). A trigger keeps it **two levels deep**; sibling names are unique (case ignored). V16 seeded the 12 old categories as the top level (same order and icons, slugs like `phones-tablets`) with 46 subcategories, and moved every listing to `listings.category_id` (the old `category` column is gone).
- **Slugs are the public name** (links, API, search filter) and never change, so renaming keeps links working. Made from the name (`Women's shoes` → `womens-shoes`, `-2` if taken).
- `catalog.application.CategoryService` keeps the tree in memory as an immutable snapshot, rebuilt after an admin change commits and at most a minute old on other API instances.
- Sellers send a category **slug**; it must be visible and as specific as the tree goes (`SUBCATEGORY_REQUIRED` if it has visible subcategories; `UNKNOWN_CATEGORY` otherwise). None = `other`. A listing may keep its current category on edit even if it was since hidden or split.
- **Hidden** = left out of `/listings/categories` and the sellers' choices; its listings stay up and are found under the parent. `other` is the catch-all: no subcategories, can't be hidden or deleted. **Delete** only when no listing (any status) and no subcategory uses it (`CATEGORY_IN_USE`: hide instead).
- Search `?category=<slug>`: a top-level slug includes its subcategories; an unknown slug returns no results. Cards and the listing page carry `category {slug, name, parentSlug, parentName}`.
- Admin (`/api/v1/admin/categories`): tree with listing counts + allowed icon keys, create, update (name, icon, hidden), move up/down, delete. Every change goes to the audit log (`catalog.category-*`).
- Web: home tiles and the search category bar come from the API (a second row of subcategory chips when one is open, with counts); breadcrumb Category › Subcategory on listings; the listing form groups subcategories under their category; `/admin/categories` screen.

**Moderation (Phase 3, 2026-12-23):** migration `V18__catalog_moderation_thumbnails.sql` (`listing_reports`, `banned_words`, `listings.taken_down_at/_reason`, `listing_images.thumb_key`).
- **Report:** `POST /api/v1/listings/{id}/reports` (signed in; reason `SCAM | PROHIBITED | FAKE | MISLEADING | OFFENSIVE | OTHER` + note). One open report per person per listing (partial unique index; repeating is a no-op), 10 an hour per user, not on your own listing (`OWN_LISTING`). Reports **never hide a listing by themselves**, so nobody can knock out a competitor. Reporters aren't shown to the seller or in the admin screen.
- **Admin** (`/api/v1/admin/moderation`): queue of reported listings (longest-waiting first) and removed ones; **take down** with a reason (status `REMOVED` + `taken_down_*`, open reports become `UPHELD`), **restore** (comes back `PAUSED`, or `DRAFT` if never published; the seller publishes it), **dismiss** (reports become `DISMISSED`). All audited (`catalog.listing-taken-down`, `catalog.listing-restored`, `catalog.reports-dismissed`, `catalog.banned-word-*`). Orders already placed carry on.
- The seller gets a bell notification and an email (`listing.taken-down`, `listing.restored` events). A seller's own delete is also `REMOVED` but has no `taken_down_at`, and can't be restored.
- **Banned words:** admin-managed; 27 seeded. Whole words, ignoring case, accents and punctuation; checked on create, edit and publish (`BANNED_WORDS`, names the phrase). Adding a word doesn't touch listings already live. Look-alike spellings ("c0caine") are not caught: that is what reports are for.
- Web: *Report this listing* on the listing page, `/admin/moderation`, a tile on the admin home.

**Thumbnails (Phase 3, 2026-12-23):** attaching a photo publishes `listing.photo-added`; the worker (`catalog.thumbnails` queue, one at a time) makes a JPEG at most 640 px on the longer side: turned upright (EXIF), on white if transparent, no metadata. Stored next to the original as `<name>_thumb.jpg`; the key is saved in `listing_images.thumb_key` (written by SQL only, never by the entity).
- API photos carry `url` and `thumbUrl`; `coverUrl` is the thumbnail. Until it exists both are the full photo, so nothing waits for the worker. Photos over 50 megapixels or unreadable keep the full photo (logged, not retried); storage errors are retried.
- V18 queued a job for every photo that already existed. Removing a photo deletes both files.

**Storefronts (Phase 3, 2026-12-23):** `GET /api/v1/stores/{id}` (public: name, completed orders, live listings, on Kova since; never the legal name or contacts) and `GET /api/v1/listings/search?store={id}`. Web: `/stores/[id]`, server-rendered, with search inside the store and sorting; linked from the listing page, the cart and the seller's settings.

---

## 16. Trust layer (Phase 4)

- **Reviews** only from `COMPLETED` orders, one per order.
- **Trust score** per vendor, computed by the worker from completed orders, dispute rate, on-time shipping and ratings.
- **Verified badge** for KYC-verified vendors with a strong track record. Shown as **"Trusted seller"**, because every store already says "Verified seller" (identity checked).
- Shown on listings and storefronts.

**Implemented (Phase 4, 2026-12-23), `com.kova.reviews`:** migrations `V22__identity_suspensions.sql`, `V23__reviews_trust.sql` (`reviews`, `vendor_trust`, `user_reports`).

**Reviews**
- `GET/PUT /api/v1/orders/{id}/review` (buyer writes; seller can read), 1 to 5 stars + comment ≤ 1000. No deadline to write one; it can be changed for **14 days** after posting (`REVIEW_LOCKED`). Shown with first name and an initial ("Tunde B."), copied when written.
- Seller replies **once**: `POST /vendor/reviews/{id}/reply`. The seller gets a bell notification for a new review, the buyer for a reply.
- Public: `GET /stores/{id}/reviews` (cursor), `GET /stores/{id}/trust` (average, stars, badge, on-time percent once 5 orders were due).
- An admin can hide a review and show it again (`/admin/reviews/{id}/hide|show`, audited). Hidden = not shown, not counted, not editable.

**Trust score (0 to 100, last 12 months), `domain.TrustScore`**
- Reviews 40 + disputes 30 + shipped on time 20 + volume 10. The review average starts from five neutral 4-star reviews, so one bad review can't sink a small seller. Dispute points fall to 0 at a 10% loss rate. On time = shipped by `ship_by`; paid orders the seller cancelled or never shipped count as late; a buyer's cancellation doesn't.
- No score before 5 completed orders. The number is **private** (the seller, `GET /vendor/trust`); the public sees stars, on-time percent and the badge.
- **Badge:** score ≥ 80, 10+ completed orders, 3+ reviews averaging ≥ 4, ≥ 90% on time, ≤ 5% disputes lost. Lost again when it stops being true. Earning it sends an email.
- Worker queue `reviews.trust` recounts a seller **from scratch** on shipped, completed, refund, dispute-resolved and review events, plus nightly at 03:30. One recount per seller at a time (advisory lock).

**Reports about people**
- `POST /api/v1/reports` with `context` `STORE | ORDER | REVIEW` + id; Kova works out who it is about (on an order: the other side). Reasons `SCAM | OFF_KOVA_PAYMENT | FAKE_ITEMS | ABUSE | OTHER`. One open report per reporter, person and place; 10 an hour. As with listings, a report never does anything by itself.
- Kova files `LOST_DISPUTES` itself (§13).
- Admin `/api/v1/admin/people`: reported and suspended people with their history and lost disputes. **Close** (upheld or nothing wrong) or **suspend** with a reason.
- **Suspension** (`identity.api.AccountSuspensions`, `users.status = DISABLED`): signed out everywhere, no sign-in, store page gone, listings paused by the worker, reason emailed. Paid orders carry on by the usual rules (ship deadline, auto-release, refunds). Reinstating leaves listings paused. Not for admins. An access token already issued works for up to 15 minutes, but can't publish.
- Web: reviews and badge on `/stores/[id]` and the listing page, review form and reply on the order page, *Your reputation* on `/seller`, *Report this seller / buyer / review*, `/admin/people`.

---

## 17. In-app chat (Phase 5)

- **Spring WebSocket + STOMP.** One conversation per buyer–vendor–listing. Messages stored in Postgres.
- Redis pub/sub relay only if running more than one API instance.
- **Off-app detection:** messages containing phone numbers, account numbers or "WhatsApp"-type keywords show a warning to the sender and are flagged for admin.

**Implemented (Phase 5, 2026-12-23), `com.kova.chat`, ADR 0011:** migration `V24__chat.sql` (`conversations`, `chat_messages`).
- `POST /api/v1/conversations` with a `listingId` (a buyer asks) or an `orderId` (either side of the order) returns the same conversation every time. It stays out of the lists until someone writes. Sellers can't start a chat with someone who hasn't written or ordered.
- **Send over HTTP, receive over WebSocket.** `POST /conversations/{id}/messages` (text ≤ 2000, `clientId` makes retries safe, 40 a minute); `GET` for pages back in time; `/read`; `/unread-count`. Live: `/ws`, STOMP, `/user/queue/chat`; the access token is in the CONNECT frame, the socket closes when it expires, only the web origin may connect.
- Unread counts live on the conversation row, changed in the same transaction as the message (the row is locked, so messages keep their order).
- Unread for 3 minutes → one bell and email (no message text in it), not repeated until they read the chat.
- Names shown: the store's name to the buyer, "Tunde B." to the seller. No contact details.
- **Off-app detection, `domain.ContactDetector`:** phone numbers (also spaced, dotted, in words or with the letter o), 10-digit account numbers, emails, links, other apps, talk of paying outside Kova. The message **is delivered**; the sender sees why to stay on Kova, the reader sees a caution, and it lands in the admin queue. It ignores prices, dates and IMEIs. It guesses: disguises get through and false alarms happen, so it never blocks or punishes.
- **Admin** `/api/v1/admin/chats/flagged`: only the flagged messages. *Nothing wrong* or *Report the sender* (puts them in People, §16). Reading a whole chat (`/{id}`) is possible and **always audit-logged** (`chat.read-by-admin`).
- Either person can report the other (§16). A suspended person can't send or receive.
- Not in v1: photos in chat, typing indicator, "seen" ticks, deleting messages.
- Web: *Message seller* on listings, *Message …* on orders, `/messages`, `/messages/[id]`, unread count in the header, `/admin/chats`.

---

## 18. Frontend

| Area | Decision |
|---|---|
| Framework | **Next.js** App Router |
| Rendering | **SSR** for public pages (listings, storefronts, search) for SEO and fast first load on slow networks. Client components for dashboards |
| UI | Tailwind + **shadcn/ui**, **mobile-first** design |
| Data | **TanStack Query** |
| API types | springdoc → OpenAPI spec → **generated TypeScript types/client**. A backend contract change breaks the frontend build, not production |
| Auth | **BFF pattern:** Next.js route handlers hold the refresh token in an httpOnly, Secure, SameSite cookie. The access token lives in memory only |
| PWA | Installable + offline page only (owner, 2026-12-18). `app/manifest.ts`, icons in `public/icons` (made by `scripts/make-icons.mjs`), `public/sw.js`: stores nothing but `offline.html` and shows it when a page can't load. Registered in production builds only; after changing `offline.html`, raise the number in `sw.js` |
| Hosting | **Vercel** (free tier) |
| Later | React Native (Expo) app once the web version proves itself |

**Implemented (Phase 1), `frontend/`:** Next.js 16 (App Router, Cache Components on), Tailwind 4, shadcn/ui (Base UI primitives), TanStack Query.

| Piece | Detail |
|---|---|
| BFF auth | `src/app/api/auth/session/[...path]` (sign-in calls and become-seller, fixed allow-list), `/api/auth/refresh`, `/api/auth/logout`. Refresh token in cookie `kova_rt` (`httpOnly`, `SameSite=Strict`, `Path=/api/auth`, `Secure` in prod). ADR 0004 |
| API calls | Browser → `/api/v1/*` → `next.config.ts` rewrite → Spring (`KOVA_API_URL`, server-side env) |
| Client | `src/lib/api/client.ts`: `openapi-fetch` typed by `schema.d.ts`; middleware adds the token, refreshes once on 401. `token-store.ts` keeps the access token in memory and serialises refreshes |
| Types | `OpenApiSpecIT` writes `docs/api/openapi.json`; `pnpm gen:api` → `src/lib/api/schema.d.ts`. Record fields are `required` unless `@Nullable` (`OpenApiNullability`). CI fails if either file is stale |

**Implemented (Phase 2), `frontend/`:**

| Area | Pages |
|---|---|
| Public | **Marketplace home (owner request 2026-12-17: "an actual marketplace, listings should matter more")**: forest hero with a big search box, then the brand line and three trust chips; a card of 12 category tiles with live counts overlapping the hero; **Just listed** grid; a shelf for each of the 3 busiest categories. The explainer (how it works, selling) lives in the footer. Header: logo, search box (not on `/` and `/search`, which have their own), Orders, bell, Account, and *Sell* / *My store*. `/search?q=&category=&condition=&state=&minPriceKobo=&maxPriceKobo=&sort=&page=` server-rendered, category chips, filter row (sort, condition, state, price), pages. Listing page: breadcrumb and *More in <category>*. The first page of **Just listed** is 20 cards rendered on the server (`lib/server/public-api.ts`, no cache, so new listings show at once), more with *Show more* (cursor, TanStack `useInfiniteQuery`). `/listings/[id]` server-rendered for sharing and SEO; a draft or paused listing falls back to a signed-in fetch so its seller can still open it. Buy box: quantity, live quote, *Buy now*; the seller sees *Manage listing* instead |
| Buying | `/checkout/[listingId]?qty=` a saved address or a new one, then Paystack. `/cart` (by seller; count in the header) → `/checkout` pays for all of it → `/checkouts/[id]` when it made several orders. Paystack returns to `/orders/[id]?checkout=done`, which calls `verify-payment` and polls until paid. `/orders`, `/orders/[id]` (timeline, cancel, *I got it*, *Report a problem* with photos, dispute outcome), `/orders/[id]/receipt` (PDF fetched with the session and shown from memory) |
| Seller (`/seller`) | Overview (wallet, to ship, 30-day sales, setup reminder), Listings (filter by status, create, edit, photos straight to R2, cover, publish / pause / delete), Orders (by stage; ship with tracking note, cancel), Wallet (balances, withdraw: amount → emailed code → confirm with a fresh `Idempotency-Key`; withdrawals; statement), Disputes (respond with photos), Settings |
| Admin (`/admin`) | Today (counts), Withdrawals (approve / decline), Disputes (both sides' notes and photos, past losses, refund or release with a reason), Payments (held payments, failed refunds), Reconciliation (runs + *check today so far*) |
| Everywhere | Header: Orders, Seller / Admin by role, **bell** (unread count every 30 s; opening it marks all read), Account. Sign-in returns to `?next=` (same-site paths only) |

- Role checks sit in each page (`components/gates.tsx`), not in the layouts, so Next's instant-navigation check can render the page segment. The API enforces the same rules.
- Photos use a plain `<img>` (`components/market/photo.tsx`): they come from the bucket's CDN at upload size.
- Amounts are kobo in the API and shown with `naira()` (`lib/format.ts`); dates in Lagos time.
| Screens | `/` · `/login` (buyer code) · `/vendor/signup` · `/vendor/login` · `/vendor/onboarding` (store → BVN → payout account) · `/account` (name, addresses, become a seller) · `/admin/login` |

Screens: public home/search/listing/storefront · buyer orders/disputes · vendor onboarding/KYC, listings, orders, wallet/withdrawals · admin disputes/withdrawals/moderation/audit/DLQ.

### 18.1 Design system (owner delegated the choices, 2026-12-16)

Brief: modern, young, stands out, green in it. Kova is **a marketplace with escrow built in** (verified sellers, money held until delivery), so the look is a bold marketplace with fintech trust: deep green for trust, sunflower for energy.

| Token | Value | Use |
|---|---|---|
| `forest` | `#0b3b2c` | Brand ground: hero, footer, auth side panel, "done" moments |
| `leaf` (`primary`) | `#0a7f4b` | Buttons, links, progress, focus rings (white text passes WCAG AA) |
| `sun` | `#ffd23f` | The one sharp accent: main CTA on green, "money held" badge, active step, seller band |
| `mint` | `#dcf5e6` | Soft surfaces: chips, step numbers, notes |
| `background` / `card` / ink | `#f6f8f4` / `#ffffff` / `#0f1a14` | Page, panels, text |
| `destructive` | `#c4261b` | Errors only |

- **Type:** **Unbounded** (display, 500/700, tight tracking) for headings and numbers; **Figtree** (body). Both via `next/font` (self-hosted, subset, `swap`). Body 16px+, inputs 16px (no iOS zoom).
- **Shape:** pill buttons (`h-12`, `lg` `h-14`), 12–14px inputs, 24px panels. No borders on panels; a 5% ring instead.
- **Logo:** `components/brand/logo.tsx`, a shopping cart whose basket is a padlock (sun shackle, keyhole) + lowercase "kova" wordmark. Tones: forest (on light) and sun (on dark). Favicon `src/app/icon.svg` (same drawing), iOS home-screen icon `src/app/apple-icon.png` (180px).
- **Picture:** `components/brand/escrow-scene.tsx`, a Kova listing from a verified seller with a "Buy safely" button and the "₦… held" badge. Hero of the home page and the auth side panel.
- **Motion:** one orchestrated moment (the listing's parts appear in turn on the home page, then the badge drops in); otherwise `animate-rise` on new content, `animate-pop` on code digits and completed steps, `scale(.98)` on press. All off under `prefers-reduced-motion`.
- **Icons:** lucide-react. Every button carries one (`data-icon="inline-start"`, or `inline-end` for "next" arrows); `SubmitButton icon={…}`. Key inputs show a leading icon (`Field icon={…}`; passwords always a lock).
- **Components:** `components/form.tsx`: `Field`, `PasswordField` (show/hide), `CodeInput` (one real input drawn as 6 boxes, so paste and autofill work), `SubmitButton` (spinner), `ErrorAlert`, `FormHeading`.
- **Layouts:** route groups: `(site)` = header + footer; `(auth)` = split screen (forest picture panel on desktop, form only on phones).
- **Light only** for now; dark mode later.
- **Voice:** short, second person, Nigerian context (₦, sellers, delivery). Everything user-facing reads as a real product: no "practice project" or "coming soon" disclaimers; features not built simply don't appear. No made-up stats or testimonials.

---

## 19. Security and guardrails

| Area | Decision |
|---|---|
| Rate limits | **Bucket4j + Redis.** Stricter on auth, OTP, checkout, disputes, withdrawals. `@RateLimit("policy")` on controller methods (per IP) or `RateLimiter.check(policy, key)` (per email/user). Policies in `kova.rate-limits.policies`: `login` 10/min, `otp-send` 5/10 min, `otp-verify` 20/10 min, `refresh` 30/min, `kyc-submit` 5/h, `bank-set` 5/h. 429 `RATE_LIMITED` + `Retry-After`. Bucket4j has its own Redis client (`RateLimitConfig`) |
| Input | Body size limits, Bean Validation on all DTOs, **unknown JSON fields rejected** |
| Web | Strict CORS (frontend origin only), security headers, HTTPS only (Caddy) |
| Proxy | `server.forward-headers-strategy=framework` so client IPs are correct behind Caddy |
| Secrets | Env vars only. GitHub Actions secrets → `.env` on the VPS. Never committed |
| Encryption | BVN with **AES-GCM**, key from env. Passwords with Argon2id. OTPs and refresh tokens hashed |
| Logs | PII masked (emails partially, phone numbers, BVN never logged) |
| Audit log | Every admin action and money action: who, what, when, before/after, IP. `AuditTrail.record(...)` writes an `audit.recorded` event to the outbox in the caller's transaction; worker consumer `admin.audit` inserts into `audit_log` (append-only, enforced by a trigger). Phase 1 actions: `admin.created`, `admin.login`, `auth.account-locked`, `auth.refresh-token-reuse`, `identity.became-seller`, `vendor.kyc-submitted/verified/rejected`, `vendor.bank-account-set` |
| Fraud | Velocity checks (orders/withdrawals per hour), new vendor limits, withdrawals > ₦500k need admin approval, amount-mismatch holds, buyer IP/user agent stored as metadata for checks |
| Webhooks | Signature verified, raw body stored, idempotent |
| Dependencies | Dependabot + OWASP dependency check in CI |

---

## 20. Observability

- **JSON logs**: Spring Boot structured logging, `logstash` format on Logback (ADR 0003). `traceId`/`spanId` from Micrometer Tracing (Brave), `requestId` from `RequestIdFilter` (also echoed in `X-Request-Id`), all in the MDC on every line. The `local` profile uses readable text logs.
- **Errors**: RFC 9457 Problem Details (`application/problem+json`) with extra `code` and `requestId`; validation errors add `errors: [{field, message}]` (`GlobalExceptionHandler`).
- **Spring Actuator**: health, liveness and readiness. **Startup check** (owner decision: start and report, don't refuse): once up, `DependencyReport` logs one line, e.g. `Kova [api,local] dependencies: postgres UP · redis DOWN (…) · mail UP`, plus RabbitMQ for the worker. Readiness (`/actuator/health/readiness`) includes db + redis, so it is DOWN until they are back. Requests that need a missing service get **503 `SERVICE_UNAVAILABLE`** (`Retry-After: 30`). Postgres is the exception: Flyway runs at startup, so without it the app cannot start; `DatabaseUnavailableFailureAnalyzer` says so in two lines. The rate limiter connects to Redis on first use, not at startup.
- **Micrometer → Prometheus → Grafana Cloud** (free tier).
- Business metrics: orders placed/paid, GMV, escrow total, withdrawals ok/failed, DLQ depth, webhook lag.
- **Alerts:** DLQ not empty, reconciliation mismatch, stuck withdrawal/refund, outbox backlog growing, error rate spike.

---

## 21. Testing

| Level | Tools |
|---|---|
| Unit | JUnit 5, AssertJ, Mockito |
| Integration | **Testcontainers** (Postgres, RabbitMQ, Redis), `@SpringBootTest` |
| Module boundaries | Spring Modulith `ApplicationModuleTest` + `verify()` |
| External APIs | **WireMock** (Paystack, KYC, email, SMS) |
| Money logic | **jqwik** property tests for fees and ledger (balances always sum to zero, never negative) |
| Concurrency | Duplicate webhook, double withdrawal click, two buyers racing for the last item, auto-release vs dispute race |

- Coverage target: **~90% on orders, ledger, wallet, payments.**
- CI runs the full suite on every push.

---

## 22. Infra and deployment

The **app never runs in a container.** It runs on a JDK. Docker Compose is for backing services only.

### 22.1 Local
| Piece | Detail |
|---|---|
| Services | `docker compose -f infra/compose.dev.yml up -d`: Postgres 18 (**host port 5433**), Redis 8 (**6380**), RabbitMQ 4 + management UI (5672, 15672), **Mailpit** (1025, UI 8025). Non-default ports avoid a Postgres/Redis already installed in WSL; `application-local.yml` points at them |
| Object storage | Cloudflare R2 directly, also in development (owner decision 2026-12-17; no local stand-in). Tests use the simulated storage |
| Run API | `./mvnw spring-boot:run -Dspring-boot.run.profiles=api,local` (port 8080, Swagger UI at `/swagger-ui.html`) |
| Run worker | `./mvnw spring-boot:run -Dspring-boot.run.profiles=worker,local` (port 8081, Actuator only) |
| Tests | `./mvnw test` in `backend/`: unit (`*Test`, `*Tests`) + Testcontainers integration (`*IT`). Needs Docker |
| Frontend | `pnpm install` then `pnpm dev` in `frontend/` (port 3000). Copy `.env.example` to `.env.local` (`KOVA_API_URL=http://localhost:8080`). After an API change: `./mvnw verify` (writes `docs/api/openapi.json`) then `pnpm gen:api` |
| Email templates | `cd emails && pnpm install && pnpm dev` (preview at http://localhost:3001). After a change: `pnpm export`, commit the HTML |
| Admin account | `cd backend && ./mvnw -q -Pcreate-admin` (asks for the email) or `./mvnw -q -Pcreate-admin -Demail=you@kova.ng`. Prints password + TOTP secret once. The `create-admin` Maven profile runs the app with `local,cli` (cli logs only warnings) |
| Codes in dev | Emails arrive in Mailpit, http://localhost:8025 |
| Payments and photos locally | `backend/.env` also holds `KOVA_PAYSTACK_SECRET_KEY` / `KOVA_PAYSTACK_PUBLIC_KEY` (test mode), `KOVA_PAYMENTS_PROVIDER=paystack`, `KOVA_PAYOUTS_PROVIDER=simulated`, and `KOVA_STORAGE_PROVIDER=r2` with `KOVA_R2_ENDPOINT`, `KOVA_R2_BUCKET`, `KOVA_R2_ACCESS_KEY_ID`, `KOVA_R2_SECRET_ACCESS_KEY`, `KOVA_R2_PUBLIC_URL`. Names in `backend/.env.example`. The bucket needs a CORS rule allowing `PUT` from `http://localhost:3000`. Paystack webhooks can't reach localhost: the return page's verify call marks orders paid instead |
| Real email locally | Optional `backend/.env` (git-ignored) with `KOVA_SMTP_*`, `KOVA_SMTP_AUTH=true`, `KOVA_SMTP_STARTTLS=true`, `KOVA_MAIL_FROM`. Start with `set -a; . backend/.env; set +a` before `java -jar`/`./mvnw`. Resend without a verified domain sends only from `onboarding@resend.dev` and only to the Resend account's own address. If ports 587/465 are blocked (some ISPs), use Resend's port **2587** |
| Environment | `backend/.env.example` lists every variable a server needs (no values). Locally none are needed: the `local` profile has dev values. `infra/.env.example`: optional compose passwords |
| Database GUI | TablePlus/DBeaver: PostgreSQL, `127.0.0.1:5433`, user/password/db `kova`. Migrations are in `flyway_schema_history` |
| JDK | Java 25 required |
| Editor | VS Code (WSL) with the extensions in `.vscode/extensions.json` |

### 22.2 CI/CD (GitHub Actions)
- **CI** (every push/PR): build → unit + integration tests (Testcontainers) → OpenAPI spec check (`docs/api/openapi.json` must match the code) → frontend: regenerate types (must match `schema.d.ts`), lint, typecheck, build.
- **CD** (merge to `main`): build the jar → copy to the VPS over SSH → restart `kova-api` and `kova-worker` systemd services → health check. Flyway migrates on startup.
- Frontend auto-deploys on **Vercel**.

### 22.3 Production
| Piece | Where |
|---|---|
| API + worker | VPS, JDK 25, **systemd** services |
| Redis, RabbitMQ, Caddy | VPS, `infra/compose.prod.yml` |
| Postgres | **Neon** |
| Files | **Cloudflare R2** |
| Monitoring | **Grafana Cloud** |
| Backups | Neon backups + weekly `pg_dump` to R2 |

---

## 23. Phase plan

Every phase ends with **tests passing, `SYSTEM.md` updated, `NOTES.md` updated**.

### Phase 0: Setup ✅ (2026-12-15)
Done: all items below, 231 tests passing, ADRs 0001–0003. Open: MinIO replacement and OWASP dependency check (§24).
- Maven project (Java 25, Spring Boot 4.1.3), module packages, Spring Modulith verify test
- `api` / `worker` profiles, virtual threads
- `compose.dev.yml` (Postgres, Redis, RabbitMQ, Mailpit; S3 stand-in pending, §24)
- Flyway baseline, shared kernel (`Money`, UUIDv7, public refs, error format)
- Outbox table + relay + RabbitMQ topology (exchange, retry queues, DLQ) + `processed_messages`
- JSON logging, Actuator, springdoc
- CI workflow, Testcontainers base test class

### Phase 1: Identity ✅ (2026-12-16)
Done: all items below, 300 backend tests passing, frontend builds, ADRs 0004–0006. KYC and bank lookup/recipient run on **simulators** until there are keys (owner decision; §24). SMS removed for now (email only); phone stored unverified. Frontend redesigned to the Kova design system (§18.1).
- Users + roles, vendor signup (password + OTP), buyer passwordless login
- JWT (Resource Server) + refresh rotation + reuse detection
- Admin seed CLI + TOTP
- Vendor onboarding: KYC (BVN via `KycProvider`), bank resolve, Paystack recipient
- Rate limits, guardrails, audit log
- Next.js skeleton: BFF auth, login/signup, vendor onboarding screens, OpenAPI type generation

### Phase 2: Escrow engine ✅ (2026-12-17)
Done: all items below; backend tests passing, frontend lint/typecheck/build clean, ADRs 0007–0009. Smoke-tested on the running stack with **Paystack test mode** (real checkout URL) and **R2** (presigned upload, public photo URL). Payouts stay **simulated** locally (`KOVA_PAYOUTS_PROVIDER=simulated`). Backup copy job moved to Phase 5 (no production database yet).
Owner decisions (2026-12-17): Paystack **test mode** (real API, keys in env); listing **photos moved here from Phase 3** (Cloudflare R2); disputes and admin screens stay in this phase (needed to test withdrawals and refunds); no SMS; PDF receipts generated on demand.
- Listings (title, description, price, stock, delivery window, up to 6 photos on R2) + stock reservation
- Home page = newest listings grid (search joins it in Phase 3); listing page; sellers browse and buy like buyers
- Buy now → delivery address → order → Paystack checkout → webhook + verify → `PAID`
- Ledger (accounts, journal, trigger, balances) + FeeCalculator + new vendor limits
- Ship / confirm / auto-release, ship deadline + grace + refunds
- Wallet + withdrawals (email OTP, min, admin approval > ₦500k) + transfer webhooks
- Disputes + admin resolution
- Notifications (email + in-app) + PDF receipts (generated when the email's button is clicked; not stored)
- All scheduled jobs + reconciliation + invariants
- Frontend: listing page, checkout, buyer orders, seller dashboard (overview, listings, orders, wallet, settings), admin disputes/withdrawals


### Phase 3: Marketplace (built, waiting for the owner's browser test)
Done: category tree, delivery confirmation (2026-12-18); moderation, photo thumbnails, storefronts, saved addresses, cart, payout account change, installable app (2026-12-23).
Owner decisions (2026-12-18): categories are a **two-level** admin-managed tree (category → subcategory; the 12 fixed ones become the top level); a multi-seller cart charges the service fee **per seller order**, exactly as if each were bought alone; **payout account change** is built in this phase (email code + admin review + security email); PWA = **installable + offline page** only. Already done early: search with filters and Load more (§15), SSR public pages.
- Categories, thumbnails, moderation
- Search (full-text + trigram, filters, cursor pagination), on the home page alongside the newest listings
- **Delivery confirmation** (§9.4): shipping details, delivery code, rider link, 24h check window, release on proof
- Storefronts, buyer profiles (saved addresses), cart with multi-vendor checkout
- Payout account change (email code + admin review + security email)
- SSR public pages, PWA

### Phase 4: Trust (built, waiting for the owner's browser test)
Done 2026-12-23 (§16): reviews with replies, trust score, Trusted seller badge, reports about people, account suspension. Defaults chosen while building (weights, badge thresholds, 14-day edit window, private score, 3 lost disputes) are the owner's to change.

### Phase 5: Chat (built, waiting for the owner's browser test) and launch
Done 2026-12-23 (§17): chat with live updates, off-app contact detection and flagging. **Still to do before launch:**
- CD to VPS (systemd + Caddy), Grafana Cloud

---

## 24. To verify before going live
- Paystack **settlement settings**: funds must stay in the Paystack balance for transfers.
- Whether **stamp duty also applies to incoming payments** of ₦10,000 or more (affects the margin).
- Which KYC provider (EaseID / Dojah / Prembly) to keep after the trials.
- **Email (2026-12-16):** sending provider Resend or Brevo (both are send-only; neither hosts mailboxes). Official mailboxes (hello@, support@) need a separate host, e.g. Zoho Mail. Kova only needs SMTP: set `KOVA_SMTP_*` + `KOVA_MAIL_FROM`; login + STARTTLS are on by default (`KOVA_SMTP_AUTH`, `KOVA_SMTP_STARTTLS`), off in the `local`/`test` profiles for Mailpit. Needs SPF + DKIM on the domain.
- **Object storage:** R2 is used directly in development (owner decision 2026-12-17), so no local S3 stand-in is needed. Before launch use a **separate production bucket** and keys.
- **Real providers** (ADR 0006): pick and wire the KYC provider (`kova.kyc.provider`), Paystack for bank list / account resolve / transfer recipients (`kova.banking.provider`, with the Phase 2 Paystack client). Simulators must be off in prod.
- **Client IP behind the BFF:** with Next.js (Vercel) in front, Spring sees the Vercel server's IP, so per-IP rate limits would lump users together. Before launch: forward the real client IP from the BFF and trust it only from known proxies (Caddy `trusted_proxies`).
- **Several partial refunds on one payment** (a cart where more than one seller's order is refunded) worked in Paystack **test mode** on 2026-12-23, but their public docs don't promise it. Ask Paystack support to confirm for live.
- **SMS (owner decision 2026-12-16: later):** Termii + sender ID approval, `SmsSender`, phone verification by code, phone + password sign-in, SMS alerts. Phones are stored unverified until then (`users.phone_verified_at` stays null); when SMS ships, existing users are asked to verify. A phone is unique only once verified (partial index), so unverified numbers can repeat.
- **Refresh token cleanup:** done, daily cleanup job (§7).
- **Paystack webhook URL:** set `https://<api host>/api/v1/payments/paystack/webhook` in the Paystack dashboard once deployed (localhost can't receive it; the return page's verify call covers local testing).
- **Chat in production:** Vercel does not forward WebSockets. Set `NEXT_PUBLIC_KOVA_WS_URL=wss://<api host>/ws` and let Caddy pass `/ws` to the API.
- **Privacy notice:** tell users that chats are checked for contact details and that staff may read a reported or flagged chat.
- **R2 CORS:** each web origin (localhost:3000 now, the production domain later) needs a CORS rule on its bucket allowing `PUT` with `content-type`, or browser photo uploads fail.
- **Receipt font:** receipts print `NGN` because the built-in PDF fonts lack ₦; embed a font with the sign if wanted.
- **OWASP dependency check (§19):** needs a free NVD API key stored as a GitHub Actions secret; without one the scan is too slow and gets rate-limited. Dependabot is already on.