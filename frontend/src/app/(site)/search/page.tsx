import { PackageSearch, WifiOff } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { cn } from "cn";
import { CategoryIcon } from "@/components/market/category-icon";
import { Empty } from "@/components/market/bits";
import { CategoryBar } from "@/components/market/category-bar";
import { ListingGridSkeleton } from "@/components/market/listing-card";
import { SearchBar } from "@/components/market/search-bar";
import { buttonVariants } from "@/components/ui/button";
import { locate, tintAt } from "@/lib/categories";
import { categories, search } from "@/lib/server/public-api";
import type { Schemas } from "@/lib/format";
import { SearchResults, type SearchQuery } from "@/components/market/search-results";
import { Filters } from "./filters";

type Params = Record<string, string | undefined>;
type Condition = Schemas["ListingCard"]["condition"];
type Sort = "RELEVANCE" | "NEWEST" | "PRICE_LOW" | "PRICE_HIGH";

export async function generateMetadata({ searchParams }: PageProps<"/search">): Promise<Metadata> {
  const p = flat(await searchParams);
  const at = p.category ? locate(await categories(), p.category) : null;
  return { title: p.q ? `“${p.q}”` : ((at?.sub ?? at?.top)?.name ?? "Shop everything") };
}

export default function SearchPage({ searchParams }: PageProps<"/search">) {
  return (
    <div className="mx-auto grid max-w-7xl gap-5 px-4 py-6 sm:px-6 sm:py-8">
      <Suspense fallback={<ListingGridSkeleton count={10} />}>
        <Results searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

function flat(sp: Record<string, string | string[] | undefined>): Params {
  return Object.fromEntries(Object.entries(sp).map(([k, v]) => [k, Array.isArray(v) ? v[0] : v]));
}

/** This page's URL with some params changed (undefined removes one). */
function withParams(p: Params, change: Params) {
  const next: Params = { ...p, ...change };
  const qs = new URLSearchParams(Object.entries(next).filter((e): e is [string, string] => !!e[1]));
  const s = qs.toString();
  return s ? `/search?${s}` : "/search";
}

async function Results({ searchParams }: Pick<PageProps<"/search">, "searchParams">) {
  const p = flat(await searchParams);
  const [result, tree] = await Promise.all([search(p), categories()]);
  const at = locate(tree, p.category);
  const query: SearchQuery = {
    q: p.q || undefined,
    category: at ? (at.sub ?? at.top).slug : undefined,
    minPriceKobo: p.minPriceKobo ? Number(p.minPriceKobo) : undefined,
    maxPriceKobo: p.maxPriceKobo ? Number(p.maxPriceKobo) : undefined,
    condition: p.condition as Condition | undefined,
    state: p.state || undefined,
    sort: p.sort as Sort | undefined,
  };
  const name = at ? (at.sub ?? at.top).name : undefined;
  const heading = p.q ? `Results for “${p.q}”` : (name ?? "Everything on Kova");

  return (
    <>
      <div className="grid gap-4">
        <SearchBar defaultValue={p.q} key={p.q ?? ""} />
        {tree ? <CategoryBar tree={tree} active={at ? (at.sub ?? at.top).slug : undefined} href={(slug) => withParams(p, { category: slug })} /> : null}
      </div>

      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="grid gap-1">
          {at?.sub ? (
            <Link href={withParams(p, { category: at.top.slug })} className="text-sm font-semibold text-muted-foreground hover:text-foreground">
              {at.top.name}
            </Link>
          ) : null}
          <h1 className="flex items-center gap-2 text-[26px] font-bold sm:text-[32px]">
            {at && !p.q ? (
              <span className={cn("grid size-10 place-items-center rounded-xl", tintAt(at.index))}>
                <CategoryIcon icon={at.top.icon} className="size-5" />
              </span>
            ) : null}
            {heading}
          </h1>
          {result?.total != null ? (
            <p className="text-muted-foreground">
              {result.total.toLocaleString()} {result.total === 1 ? "listing" : "listings"}
              {p.q && name ? ` in ${name}` : ""}
            </p>
          ) : null}
        </div>
      </div>

      <Filters params={p} />

      {!result ? (
        <Empty icon={WifiOff} title="Search didn't load">
          We couldn&apos;t reach Kova just now. Try again in a moment.
        </Empty>
      ) : result.items.length === 0 ? (
        <Empty icon={PackageSearch} title="Nothing matches yet">
          <p className="mb-4">Try fewer words, another spelling, or remove a filter.</p>
          <Link href="/search" className={buttonVariants({ variant: "outline" })}>
            Clear search
          </Link>
        </Empty>
      ) : (
        <SearchResults key={JSON.stringify(query)} first={result} query={query} />
      )}
    </>
  );
}
