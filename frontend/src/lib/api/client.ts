import createClient, { type Middleware } from "openapi-fetch";
import type { paths } from "./schema";
import { getSession, isExpiring, refreshSession } from "@/lib/auth/token-store";

/**
 * Typed API client. Types come from the backend's OpenAPI spec (docs/api/openapi.json, regenerate
 * with `pnpm gen:api`), so a backend contract change breaks this build instead of production.
 * Requests go to /api/v1 on this origin; next.config.ts forwards them to Spring.
 */
export const api = createClient<paths>({ baseUrl: "" });

/** Problem Details body every API error has (RFC 9457 + Kova's code and requestId). */
export type Problem = {
  status: number;
  title?: string;
  detail?: string;
  code: string;
  requestId?: string;
  errors?: { field: string; message: string }[];
};

const auth: Middleware = {
  async onRequest({ request }) {
    let session = getSession();
    if (session && isExpiring(session)) {
      session = await refreshSession();
    }
    if (session) {
      request.headers.set("Authorization", `Bearer ${session.accessToken}`);
    }
    return request;
  },
  async onResponse({ request, response }) {
    // Expired or revoked access token: refresh once and replay the request.
    if (response.status === 401 && request.headers.has("Authorization")) {
      const session = await refreshSession();
      if (session) {
        const retry = new Request(request, { headers: new Headers(request.headers) });
        retry.headers.set("Authorization", `Bearer ${session.accessToken}`);
        return fetch(retry);
      }
    }
    return response;
  },
};

api.use(auth);

/** Calls a BFF route that returns a session (sign-in, become-seller). */
export async function sessionCall(path: string, body: unknown, withAuth = false): Promise<
  { ok: true; session: { accessToken: string; accessTokenExpiresAt: string } } | { ok: false; problem: Problem }
> {
  const headers: Record<string, string> = { "Content-Type": "application/json" };
  const current = getSession();
  if (withAuth && current) headers["Authorization"] = `Bearer ${current.accessToken}`;
  const res = await fetch(`/api/auth/session/${path}`, { method: "POST", headers, body: JSON.stringify(body) });
  const json = await res.json().catch(() => null);
  return res.ok ? { ok: true, session: json } : { ok: false, problem: json ?? { status: res.status, code: "ERROR" } };
}

/** A sentence to show for an API error. */
export function describe(error: unknown): string {
  const problem = error as Problem | undefined | null;
  if (!problem || typeof problem !== "object") return "Something went wrong. Try again.";
  if (error instanceof Error) return error.message;
  if (problem.errors?.length) return problem.errors.map((e) => `${e.field}: ${e.message}`).join(" · ");
  return problem.detail ?? problem.title ?? "Something went wrong. Try again.";
}
