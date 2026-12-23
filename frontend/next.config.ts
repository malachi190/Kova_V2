import type { NextConfig } from "next";

/** Where the Spring Boot API listens. Server-side only; the browser never sees it. */
const KOVA_API_URL = process.env.KOVA_API_URL ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  // The service worker must never be cached, or a fix to it could take a day to arrive.
  async headers() {
    return [{ source: "/sw.js", headers: [{ key: "Cache-Control", value: "no-cache, no-store, must-revalidate" }] }];
  },
  // The browser calls /api/v1/* on this origin and Next forwards it to Spring: one origin, no CORS.
  // Sign-in, refresh and sign-out go through the BFF route handlers in src/app/api/auth instead.
  async rewrites() {
    return [
      { source: "/api/v1/:path*", destination: `${KOVA_API_URL}/api/v1/:path*` },
      // Live chat (WebSocket). Vercel doesn't forward these: there, set NEXT_PUBLIC_KOVA_WS_URL to the API's own address.
      { source: "/ws", destination: `${KOVA_API_URL}/ws` },
    ];
  },
};

export default nextConfig;
