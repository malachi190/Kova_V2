# 0005. One-time codes: hashed in Redis, sent during the request

- Status: accepted
- Date: 2026-12-16

## Context
Sign-up, passwordless buyer login and phone verification use 6-digit codes (SYSTEM.md §8.2). Kova's
default for side effects is the outbox → RabbitMQ → worker path (ADR 0002), but that path stores the
message payload in Postgres and in RabbitMQ.

## Decision
- Codes are stored only as `HMAC(hashing-key, purpose|subject|code)` in Redis under
  `otp:<purpose>:<subject>`, with a 10-minute TTL and an attempt counter. A Lua script checks and counts in
  one atomic step; after 5 wrong guesses the code is deleted. A new code replaces the old one.
- The code is sent **synchronously** by the API through `shared.notify.Notifier` (implemented in notifications) (email via SMTP; SMS
  later), not through the outbox, so a plain-text code is never written to a database or queue.
- Sending is rate limited per subject (`otp-send`) and per IP (`@RateLimit`).

## Consequences
- If the email provider is down, the request fails and the user simply asks again: acceptable for codes.
- Losing Redis loses pending codes only; users request new ones.
- Codes are tied to their purpose and subject (a phone code to the number it was sent to), so a code for
  one thing never works for another.
