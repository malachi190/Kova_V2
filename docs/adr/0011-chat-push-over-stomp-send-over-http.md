# ADR 0011: Chat pushes over STOMP, sends over HTTP

**Status:** accepted (2026-12-23)

## Context
Chat needs new messages to appear at once (SYSTEM.md §17: Spring WebSocket + STOMP). STOMP can carry messages both
ways, but everything Kova relies on for safe writes (validation, rate limits, Problem Details errors, retries, request
ids, typed client) lives on the HTTP side.

## Decision
- **Sending** is `POST /api/v1/conversations/{id}/messages`. Each message carries a `clientId` made by the browser, so
  a retry after a lost answer returns the first message instead of posting twice.
- **Receiving** is a WebSocket at `/ws`: one STOMP subscription, `/user/queue/chat`. Clients may subscribe to nothing
  else and may not send. Pushes go out after the database commit and are best effort: Postgres is the truth, and a page
  that reconnects loads the chat again.
- **Auth:** a browser can't set headers on a WebSocket request, so the access token is in the STOMP `CONNECT` frame
  (never in the URL, which ends up in logs). The server closes the socket when that token expires; the page reconnects
  with a fresh one. Only the web app's origin may connect.
- **Spring's in-memory broker**, not RabbitMQ's STOMP plugin: there is one API instance.

## Consequences
- One way of writing data, one set of rules and tests.
- With a second API instance, a push only reaches sockets on the instance that handled the message. Add the Redis
  pub/sub relay in `ChatPush` then. Until it exists, the other person still sees the message on their next refresh.
- Vercel doesn't forward WebSockets: in production the browser connects to the API's own address
  (`NEXT_PUBLIC_KOVA_WS_URL=wss://<api host>/ws`).
