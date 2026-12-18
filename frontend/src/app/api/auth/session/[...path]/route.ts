import { NextResponse, type NextRequest } from "next/server";
import { callApi, toBrowser } from "@/lib/server/bff";

/**
 * Every API call that returns tokens goes through here, so the refresh token can be moved into the
 * httpOnly cookie before the response reaches the browser. The upstream path comes from this fixed
 * map, never from the URL, so the route cannot be pointed anywhere else.
 */
const ENDPOINTS = new Map<string, string>([
  ["login", "/auth/login"],
  ["vendor-signup-verify", "/auth/vendor/signup/verify"],
  ["buyer-verify", "/auth/buyer/verify"],
  ["admin-login", "/auth/admin/login"],
  ["password-reset", "/auth/password/reset"],
  ["become-seller", "/me/become-seller"],
]);

export async function POST(request: NextRequest, ctx: RouteContext<"/api/auth/session/[...path]">) {
  const { path } = await ctx.params;
  const upstream = ENDPOINTS.get(path.join("/"));
  if (!upstream) {
    return NextResponse.json({ code: "NOT_FOUND" }, { status: 404 });
  }
  const body = await request.json().catch(() => ({}));
  const authorization = request.headers.get("authorization");
  const accessToken = authorization?.startsWith("Bearer ") ? authorization.slice(7) : null;
  return toBrowser(await callApi(request, upstream, { body, accessToken }));
}
