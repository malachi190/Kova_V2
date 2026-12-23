import "server-only";
import { KOVA_API_URL } from "@/lib/server/bff";
import type { Schemas } from "@/lib/format";

/**
 * Public reads for server-rendered pages (home, search, listing page): no session, fresh each request,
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

export const latestListings = () => get<Schemas["ListingPage"]>("/api/v1/listings?limit=20");
export const categories = () => get<Schemas["CategoryView"][]>("/api/v1/listings/categories");
export const listing = (id: string) =>
  /^[0-9a-f-]{36}$/i.test(id) ? get<Schemas["ListingDetail"]>(`/api/v1/listings/${id}`) : Promise.resolve(null);

export const store = (id: string) =>
  /^[0-9a-f-]{36}$/i.test(id) ? get<Schemas["StorePage"]>(`/api/v1/stores/${id}`) : Promise.resolve(null);

export const storeTrust = (id: string) =>
  /^[0-9a-f-]{36}$/i.test(id) ? get<Schemas["StoreTrust"]>(`/api/v1/stores/${id}/trust`) : Promise.resolve(null);
export const storeReviews = (id: string) =>
  /^[0-9a-f-]{36}$/i.test(id) ? get<Schemas["ReviewPage"]>(`/api/v1/stores/${id}/reviews?limit=10`) : Promise.resolve(null);

/** Search, with the page's query string passed through (only known keys). */
export function search(params: Record<string, string | undefined>) {
  const keys = ["q", "category", "minPriceKobo", "maxPriceKobo", "condition", "state", "sort", "limit", "store"];
  const qs = new URLSearchParams();
  for (const k of keys) if (params[k]) qs.set(k, params[k]!);
  return get<Schemas["SearchPage"]>(`/api/v1/listings/search?${qs}`);
}
