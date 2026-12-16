# 0004. Self-issued JWTs, rotating refresh tokens, and a BFF cookie

- Status: accepted
- Date: 2026-12-16

## Context
Kova needs stateless API auth for buyers, vendors and admins, a session that survives page reloads on a
phone, and no long-lived credential that page JavaScript can read. Only Kova issues and checks tokens.

## Decision
- **Access token:** a 15-minute JWT, HS256-signed with `kova.security.jwt-secret`, claims `sub` (user id)
  and `roles`. Verified by Spring Security's OAuth2 Resource Server (`JwtConfig`, `SecurityConfig`); no
  hand-written filter. One shared secret is enough because Kova is the only issuer and verifier.
- **Refresh token:** 32 random bytes, 30 days, stored as an HMAC (`refresh_tokens.token_hash`). Each sign-in
  starts a *family*. Every refresh marks the presented token used and issues a new one in the same family.
  A used token presented again means it was copied: the whole family is revoked (`REFRESH_TOKEN_REUSED`).
  Rows are locked `FOR UPDATE` so two refreshes of one token cannot both win.
- **BFF:** the Next.js route handlers under `/api/auth/*` receive the token pair from Spring, put the refresh
  token in an `httpOnly`, `SameSite=Strict`, `Path=/api/auth` cookie, and give the browser only the access
  token, which lives in memory. Other API calls go `/api/v1/*` → Next rewrite → Spring (one origin, no CORS).

## Consequences
- An XSS bug cannot steal a long-lived credential; a stolen access token dies within 15 minutes.
- Roles in an access token are up to 15 minutes stale; endpoints that change roles (become-seller)
  return a fresh pair.
- Two browser tabs refreshing at the same moment could trip reuse detection; the client serialises
  refreshes (`token-store.ts`). A short grace window can be added if it shows up in practice.
