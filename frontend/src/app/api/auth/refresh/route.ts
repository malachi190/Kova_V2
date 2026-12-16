import { NextResponse, type NextRequest } from "next/server";
import { REFRESH_COOKIE, callApi, clearRefreshCookie, toBrowser } from "@/lib/server/bff";

/** Swaps the cookie's refresh token for a new access token (and a rotated cookie). */
export async function POST(request: NextRequest) {
  const refreshToken = request.cookies.get(REFRESH_COOKIE)?.value;
  if (!refreshToken) {
    return NextResponse.json({ code: "NO_SESSION" }, { status: 401 });
  }
  const response = await toBrowser(await callApi(request, "/auth/refresh", { body: { refreshToken } }));
  if (response.status === 401) {
    clearRefreshCookie(response);
  }
  return response;
}
