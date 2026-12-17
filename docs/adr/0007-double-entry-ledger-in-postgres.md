# 0007. Money lives in a double-entry ledger in Postgres

- Status: accepted
- Date: 2026-12-17

## Context
Kova holds buyers' money until delivery, then pays sellers. Every naira has to be traceable, and
retries (webhooks, RabbitMQ redelivery, double clicks) must never count money twice. A plain
`balance` column that code adds to and subtracts from can drift with no record of why.

## Decision
- A double-entry ledger in the same Postgres database (`ledger` module): accounts, journal entries,
  lines, and cached balances updated in the same transaction (SYSTEM.md §10).
- Written with `JdbcClient` (explicit SQL), not JPA, so every lock and statement is visible.
- Guards in two places: code (`JournalEntry` must balance, balances may not go negative) and the
  database (deferred trigger checks each entry balances at COMMIT, append-only triggers, `CHECK
  (balance >= 0)`, unique idempotency key per entry).
- Money moves in the **same transaction** as the state change that causes it (order paid, released,
  refunded, withdrawal settled).
- Refunds are booked only when Paystack confirms them, so a failed refund needs no reversal.

## Consequences
- Wallet figures (pending, available, processing) and the statement come straight from the ledger.
- The nightly reconciliation can prove the ledger is self-consistent and matches orders and Paystack.
- A mistake is fixed with a new correcting entry, never by editing history.
- Writing a new money flow means adding a `LedgerEntries` method and a test, which is slower than
  updating a number, on purpose.
