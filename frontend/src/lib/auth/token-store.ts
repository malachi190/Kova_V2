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

/** One refresh at a time: parallel 401s share it, so the refresh token is never used twice. */
export function refreshSession(): Promise<Session | null> {
  refreshing ??= fetch("/api/auth/refresh", { method: "POST" })
    .then(async (res) => (res.ok ? ((await res.json()) as Session) : null))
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

/** True if the token expires within the next 30 seconds. */
export function isExpiring(s: Session) {
  return new Date(s.accessTokenExpiresAt).getTime() - Date.now() < 30_000;
}
