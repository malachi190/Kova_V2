/**
 * The access token, kept in memory only (never localStorage), so a script injected into the page
 * cannot read a long-lived credential. A page reload loses it; the session is restored from the
 * httpOnly refresh cookie through /api/auth/refresh.
 */
export type Session = { accessToken: string; accessTokenExpiresAt: string };

let session: Session | null = null;
let refreshing: Promise<Session | null> | null = null;
const listeners = new Set<(s: Session | null) => void>();

export function getSession() {
  return session;
}

export function setSession(next: Session | null) {
  session = next;
  listeners.forEach((l) => l(next));
}

export function subscribe(listener: (s: Session | null) => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/**
 * One refresh at a time, so the refresh token is never used twice (the API treats reuse as theft and
 * signs the session out). Inside a tab, parallel 401s share one refresh; across tabs of the same browser,
 * which share the cookie, a Web Lock makes them take turns: the second tab sends the cookie the first
 * one just rotated.
 */
export function refreshSession(): Promise<Session | null> {
  refreshing ??= withRefreshLock(async () => {
    const res = await fetch("/api/auth/refresh", { method: "POST" });
    return res.ok ? ((await res.json()) as Session) : null;
  })
    .catch(() => null)
    .then((s) => {
      setSession(s);
      return s;
    })
    .finally(() => {
      refreshing = null;
    });
  return refreshing;
}

/** Runs `fn` while holding a lock shared by every tab of this site (if the browser has Web Locks). */
async function withRefreshLock(fn: () => Promise<Session | null>): Promise<Session | null> {
  if (typeof navigator === "undefined" || !navigator.locks) return fn();
  let result: Session | null = null;
  await navigator.locks.request("kova-refresh", async () => {
    result = await fn();
  });
  return result;
}

/** True if the token expires within the next 30 seconds. */
export function isExpiring(s: Session) {
  return new Date(s.accessTokenExpiresAt).getTime() - Date.now() < 30_000;
}
