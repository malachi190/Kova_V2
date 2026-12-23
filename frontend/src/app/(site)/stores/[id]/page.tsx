import { BadgeCheck, CalendarDays, PackageCheck, PackageSearch, Search, Star, Store as StoreIcon, Tag, Truck } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { cn } from "cn";
import { Empty } from "@/components/market/bits";
import { ListingGridSkeleton } from "@/components/market/listing-card";
import { ReportPerson } from "@/components/market/report-person";
import { StoreReviews } from "@/components/market/reviews";
import { TrustedBadge } from "@/components/market/stars";
import { SearchResults, type SearchQuery } from "@/components/market/search-results";
import { Button, buttonVariants } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { search, store, storeReviews, storeTrust } from "@/lib/server/public-api";

type Sort = NonNullable<SearchQuery["sort"]>;
const sorts: [Sort, string][] = [
  ["NEWEST", "Newest"],
  ["PRICE_LOW", "Lowest price"],
  ["PRICE_HIGH", "Highest price"],
];

export async function generateMetadata({ params }: PageProps<"/stores/[id]">): Promise<Metadata> {
  const s = await store((await params).id);
  return s ? { title: s.name, description: `Shop ${s.name} on Kova. Your payment is held until your order arrives.` } : { title: "Store" };
}

/** A seller's public page (SYSTEM.md §15): who they are and everything they have for sale. */
export default function StorePage({ params, searchParams }: PageProps<"/stores/[id]">) {
  return (
    <div className="mx-auto grid max-w-7xl gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <Suspense fallback={<ListingGridSkeleton count={10} />}>
        <Storefront params={params} searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function Storefront({ params, searchParams }: Pick<PageProps<"/stores/[id]">, "params" | "searchParams">) {
  const { id } = await params;
  const sp = await searchParams;
  const q = typeof sp.q === "string" ? sp.q.trim().slice(0, 100) : "";
  const sort = sorts.find(([s]) => s === sp.sort)?.[0] ?? "NEWEST";
  const [s, first, trust, reviews] = await Promise.all([
    store(id),
    search({ store: id, q: q || undefined, sort, limit: "20" }),
    storeTrust(id),
    storeReviews(id),
  ]);
  if (!s) {
    return (
      <Empty icon={StoreIcon} title="Store not found">
        <p className="mb-4">It may have closed, or the link is wrong.</p>
        <Link href="/search" className={buttonVariants({ variant: "outline" })}>
          Browse all listings
        </Link>
      </Empty>
    );
  }
  const query: SearchQuery = { store: id, q: q || undefined, sort, limit: 20 };
  const since = new Date(s.since).toLocaleDateString("en-NG", { month: "long", year: "numeric", timeZone: "Africa/Lagos" });
  return (
    <>
      <header className="flex flex-wrap items-center gap-5 rounded-3xl bg-forest p-6 text-white sm:p-8">
        <span className="grid size-16 shrink-0 place-items-center rounded-2xl bg-sun font-display text-2xl font-bold text-forest uppercase sm:size-20 sm:text-3xl">
          {s.name.charAt(0)}
        </span>
        <div className="grid min-w-0 flex-1 gap-2">
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-[26px] font-bold break-words sm:text-[34px]">{s.name}</h1>
            {trust?.trusted ? <TrustedBadge /> : null}
          </div>
          <ul className="flex flex-wrap gap-x-5 gap-y-1.5 text-sm text-white/85">
            <Fact icon={BadgeCheck}>Identity verified</Fact>
            {trust?.rating != null ? (
              <Fact icon={Star}>
                <a href="#reviews" className="hover:underline">
                  {trust.rating.toFixed(1)} from {trust.reviews.toLocaleString()} {trust.reviews === 1 ? "review" : "reviews"}
                </a>
              </Fact>
            ) : null}
            {trust?.onTimePercent != null ? <Fact icon={Truck}>{trust.onTimePercent}% shipped on time</Fact> : null}
            <Fact icon={PackageCheck}>
              {s.completedOrders.toLocaleString()} completed {s.completedOrders === 1 ? "order" : "orders"}
            </Fact>
            <Fact icon={Tag}>{s.liveListings.toLocaleString()} for sale</Fact>
            <Fact icon={CalendarDays}>On Kova since {since}</Fact>
          </ul>
        </div>
      </header>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <form action={`/stores/${id}`} className="flex w-full max-w-sm items-center gap-2" role="search">
          <Input key={q} name="q" defaultValue={q} placeholder="Search this store" aria-label="Search this store" maxLength={100} />
          {sort !== "NEWEST" ? <input type="hidden" name="sort" value={sort} /> : null}
          <Button type="submit" variant="outline" size="icon" aria-label="Search" className="size-12">
            <Search />
          </Button>
        </form>
        <nav aria-label="Sort" className="flex gap-1">
          {sorts.map(([key, label]) => (
            <Link
              key={key}
              href={`/stores/${id}?${new URLSearchParams({ ...(q ? { q } : {}), sort: key })}`}
              aria-current={key === sort ? "true" : undefined}
              className={cn("rounded-full px-3.5 py-2 text-sm font-semibold", key === sort ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
            >
              {label}
            </Link>
          ))}
        </nav>
      </div>

      {first?.items.length ? (
        <SearchResults key={JSON.stringify(query)} first={first} query={query} />
      ) : (
        <Empty icon={PackageSearch} title={q ? "Nothing here matches that" : "Nothing for sale right now"}>
          {q ? (
            <Link href={`/stores/${id}`} className="font-semibold text-primary underline">
              See everything in this store
            </Link>
          ) : (
            "Check back soon."
          )}
        </Empty>
      )}

      {trust && reviews ? <StoreReviews storeId={id} storeName={s.name} trust={trust} first={reviews} /> : null}
      <ReportPerson context="STORE" contextId={id} label="Report this seller" title={`What's wrong with ${s.name}?`} />
    </>
  );
}

function Fact({ icon: Icon, children }: { icon: typeof Tag; children: React.ReactNode }) {
  return (
    <li className="flex items-center gap-1.5">
      <Icon className="size-4 text-sun" aria-hidden /> {children}
    </li>
  );
}
