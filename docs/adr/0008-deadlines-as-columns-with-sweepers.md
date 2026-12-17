# 0008. Order deadlines are columns, acted on by sweeper jobs

- Status: accepted
- Date: 2026-12-17

## Context
Orders wait on people: payment (30 min), shipping (delivery window + 24 h grace), confirmation (48 h
after shipping), dispute responses (48 h). Something must act when each wait runs out, exactly once,
even with several workers and restarts.

## Decision
- Each deadline is a column on its row (`expires_at`, `ship_by`, `grace_until`, `auto_release_at`,
  `respond_by`). No delayed messages, no in-memory timers.
- Worker jobs (`@Scheduled`, every minute or 15 minutes) find due ids with a partial index, then handle
  **one row per transaction**: lock with `FOR UPDATE SKIP LOCKED`, re-check the state, act.
- ShedLock (JDBC, database time) keeps each job to one worker at a time; `SKIP LOCKED` would keep it
  safe anyway.
- Jobs are off in tests (`kova.jobs.enabled=false`); tests move the timestamps with SQL and call the
  job logic directly.

## Consequences
- A deadline is visible and changeable with SQL; a restart loses nothing.
- Up to one minute of delay, which is fine for hours-long deadlines.
- One failing order is logged and skipped; it doesn't block the rest of the batch.
