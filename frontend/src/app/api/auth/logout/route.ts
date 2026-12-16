import { NextResponse, type NextRequest } from "next/server";
import { REFRESH_COOKIE, callApi, clearRefreshCookie } from "@/lib/server/bff";

export async function POST(request: NextRequest) {
  const refreshToken = request.cookies.get(REFRESH_COOKIE)?.value;
  if (refreshToken) {
    await callApi(request, "/auth/logout", { body: { refreshToken } }).catch(() => undefined);
  }
  const response = new NextResponse(null, { status: 204 });
  clearRefreshCookie(response);
  return response;
}
