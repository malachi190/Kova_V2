/**
 * Where to go after signing in: the `?next=` path if it is a path on this site, else the fallback.
 * Only same-site paths ("/orders/1"), never "//evil.example" or "https://…": an open redirect
 * would let a phishing link bounce people through Kova's sign-in.
 */
export function nextPath(fallback: string): string {
  if (typeof window === "undefined") return fallback;
  const next = new URLSearchParams(window.location.search).get("next");
  return next && next.startsWith("/") && !next.startsWith("//") && !next.startsWith("/\\") ? next : fallback;
}

/** The current page, to come back to after signing in. */
export function here(): string {
  return typeof window === "undefined" ? "/" : window.location.pathname + window.location.search;
}
