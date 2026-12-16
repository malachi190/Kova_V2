# 0003. Spring Boot structured logging; no Modulith observability for now

- Status: accepted
- Date: 2026-12-15

## Context
SYSTEM.md §20 asks for JSON logs "Logback + logstash encoder" with `traceId`/`requestId` on every line.
Spring Boot (3.4+) has structured logging built in, including a `logstash` format, on top of Logback.
Spring Modulith observability wraps every module bean in a tracing proxy. In Phase 0 that proxy broke a
servlet filter at startup and could not proxy the `final` method of the global exception handler.

## Decision
- Use Boot's built-in `logging.structured.format.console: logstash` instead of the separate
  `logstash-logback-encoder` library. Same Logback, same logstash JSON shape, one less dependency.
  The `local` profile switches back to readable text logs.
- `traceId`/`spanId` come from Micrometer Tracing (Brave bridge); `requestId` from `RequestIdFilter`.
  Both are in the MDC, so they appear on every JSON line.
- Do not add `spring-modulith-observability` for now.

## Consequences
- JSON logs work in `api` and `worker` with no extra library.
- Per-module spans are not produced automatically. Revisit when Grafana Cloud is wired up in Phase 2
  (the `final`-method proxy problem must be solved first).
