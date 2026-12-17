import "server-only";
import { KOVA_API_URL } from "@/lib/server/bff";
import type { Schemas } from "@/lib/format";

/**
 * Public reads for server-rendered pages (home feed, listing page): no session, fresh each request,
 * so a just-published listing or a price change shows at once. Returns null when the API is down or
 * the thing doesn't exist, and the page renders a fallback instead of crashing.
 */
async function get<T>(path: string): Promise<T | null> {
  try {
    const res = await fetch(`${KOVA_API_URL}${path}`, { cache: "no-store", headers: { Accept: "application/json" } });
    return res.ok ? ((await res.json()) as T) : null;
  } catch {
    return null;
  }
}

export const latestListings = () => get<Schemas["ListingPage"]>("/api/v1/listings?limit=24");
export const listing = (id: string) =>
  /^[0-9a-f-]{36}$/i.test(id) ? get<Schemas["ListingDetail"]>(`/api/v1/listings/${id}`) : Promise.resolve(null);
