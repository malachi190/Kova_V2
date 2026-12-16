# 0001. Modular monolith: one jar, two roles

- Status: accepted
- Date: 2026-12-15

## Context
Kova is built by one person, handles money, and must be cheap to run (one VPS + Neon). It still needs
background work (webhooks, transfers, emails, timers) that must not slow down or crash HTTP requests.

## Decision
- One Spring Boot application, split into business modules under `com.kova.*`. Spring Modulith's
  `verify()` test fails the build if a module touches another module's internals or modules form a cycle.
- `com.kova.shared` is an **open** module (money, IDs, errors, outbox, messaging) any module may use.
- The same jar runs in two roles chosen by Spring profile: `api` (HTTP) and `worker` (outbox relay,
  RabbitMQ consumers, `@Scheduled` jobs). `RoleGuard` refuses to start without a role.
- Each module gets `api / application / domain / infrastructure` packages when it gets code.
  The `api` package is exposed to other modules with `@NamedInterface("api")`.

## Consequences
- One build, one deploy artifact, one database; no network calls between modules.
- API and worker scale and restart independently (two systemd services).
- Boundaries are enforced by a test, not by separate deployables. Splitting a module out later is possible
  because modules already talk only by ID, through `api` packages, or through events.
