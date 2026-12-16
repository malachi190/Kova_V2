# 0002. Own transactional outbox table and relay

- Status: accepted
- Date: 2026-12-15

## Context
A business change (e.g. order paid) and the message announcing it must never disagree: no event for a
rolled-back change, no lost event for a committed one. Writing to Postgres and RabbitMQ separately cannot
guarantee that. Spring Modulith can also externalize events to AMQP (`spring-modulith-events-amqp`).

## Decision
- Our own `outbox` table, written by `Outbox.publish(...)` with `Propagation.MANDATORY` (must be inside the
  caller's transaction).
- `OutboxRelay` (worker only) polls every second, locks up to 100 unsent rows with
  `FOR UPDATE SKIP LOCKED`, publishes them to the `kova.events` topic exchange, waits for publisher confirms,
  then marks them sent.
- Consumers dedupe through `processed_messages (consumer, message_id)` in the same transaction as their work
  (`ConsumerSupport`). Failures go through TTL retry queues (10s → 1m → 5m), then a per-consumer DLQ.
- Spring Modulith's JDBC event registry is still used for **in-process** `@ApplicationModuleListener` events.
  Its AMQP externalization is not used.

## Consequences
- Delivery is at-least-once; idempotent consumers are mandatory.
- Full control over envelope format, batching, locking, retry and DLQ layout, which the spec fixes (§6).
- More code to own and test (`OutboxRelayIT`, `ConsumerSupportIT` cover it).
