import { NextResponse, type NextRequest } from "next/server";

/**
 * Backend-for-frontend helpers (SYSTEM.md §18). The refresh token lives only in an httpOnly cookie
 * that JavaScript cannot read, scoped to /api/auth so it is sent nowhere else. The browser gets
 * only the short-lived access token, which it keeps in memory.
 */
export const KOVA_API_URL = process.env.KOVA_API_URL ?? "http://localhost:8080";
export const REFRESH_COOKIE = "kova_rt";

type TokenResponse = {
  tokenType: string;
  accessToken: string;
  accessTokenExpiresAt: string;
  refreshToken: string;
  refreshTokenExpiresAt: string;
};

export type BrowserSession = { accessToken: string; accessTokenExpiresAt: string };

/** Calls the Spring API from the server, passing through the request id and client details. */
export async function callApi(
  request: NextRequest,
  path: string,
  init: { method?: string; body?: unknown; accessToken?: string | null } = {},
): Promise<Response> {
  const headers: Record<string, string> = { "Content-Type": "application/json" };
  const requestId = request.headers.get("x-request-id");
  if (requestId) headers["X-Request-Id"] = requestId;
  const userAgent = request.headers.get("user-agent");
  if (userAgent) headers["User-Agent"] = userAgent;
  if (init.accessToken) headers["Authorization"] = `Bearer ${init.accessToken}`;
  return fetch(`${KOVA_API_URL}/api/v1${path}`, {
    method: init.method ?? "POST",
    headers,
    body: init.body === undefined ? undefined : JSON.stringify(init.body),
    cache: "no-store",
  });
}

/**
 * Turns the API's token response into what the browser may see: the refresh token goes into the
 * cookie, everything else is passed through. Error responses (Problem Details) pass through as-is.
 */
export async function toBrowser(apiResponse: Response): Promise<NextResponse> {
  const body = await apiResponse.json().catch(() => null);
  if (!apiResponse.ok || !body?.refreshToken) {
    return NextResponse.json(body, { status: apiResponse.status, headers: problemHeaders(apiResponse) });
  }
  const tokens = body as TokenResponse;
  const session: BrowserSession = {
    accessToken: tokens.accessToken,
    accessTokenExpiresAt: tokens.accessTokenExpiresAt,
  };
  const response = NextResponse.json(session);
  setRefreshCookie(response, tokens.refreshToken, new Date(tokens.refreshTokenExpiresAt));
  return response;
}

export function setRefreshCookie(response: NextResponse, token: string, expires: Date) {
  response.cookies.set(REFRESH_COOKIE, token, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "strict",
    path: "/api/auth",
    expires,
  });
}

export function clearRefreshCookie(response: NextResponse) {
  response.cookies.set(REFRESH_COOKIE, "", { httpOnly: true, path: "/api/auth", maxAge: 0 });
}

function problemHeaders(apiResponse: Response): HeadersInit {
  const headers: Record<string, string> = {};
  for (const name of ["retry-after", "x-request-id"]) {
    const value = apiResponse.headers.get(name);
    if (value) headers[name] = value;
  }
  return headers;
}
