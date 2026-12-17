import { ChevronLeft, ChevronRight, PackageSearch, WifiOff } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { cn } from "cn";
import { Empty } from "@/components/market/bits";
import { CategoryBar } from "@/components/market/category-bar";
import { ListingCard, ListingGridSkeleton } from "@/components/market/listing-card";
import { SearchBar } from "@/components/market/search-bar";
import { buttonVariants } from "@/components/ui/button";
import { categoryOf } from "@/lib/categories";
import { search } from "@/lib/server/public-api";
import { Filters } from "./filters";

type Params = Record<string, string | undefined>;

export async function generateMetadata({ searchParams }: PageProps<"/search">): Promise<Metadata> {
  const p = flat(await searchParams);
  return { title: p.q ? `“${p.q}”` : (categoryOf(p.category)?.label ?? "Shop everything") };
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

/** This page's URL with some params changed (undefined removes one). Changing a filter resets the page. */
function withParams(p: Params, change: Params) {
  const next: Params = { ...p, page: undefined, ...change };
  const qs = new URLSearchParams(Object.entries(next).filter((e): e is [string, string] => !!e[1]));
  const s = qs.toString();
  return s ? `/search?${s}` : "/search";
}

async function Results({ searchParams }: Pick<PageProps<"/search">, "searchParams">) {
  const p = flat(await searchParams);
  const page = Math.max(0, Number(p.page ?? 0) || 0);
  const result = await search({ ...p, page: String(page) });
  const cat = categoryOf(p.category);
  const heading = p.q ? `Results for “${p.q}”` : (cat?.label ?? "Everything on Kova");

  return (
    <>
      <div className="grid gap-4">
        <SearchBar defaultValue={p.q} key={p.q ?? ""} />
        <CategoryBar active={p.category} href={(code) => withParams(p, { category: code })} />
      </div>

      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="grid gap-1">
          <h1 className="flex items-center gap-2 text-[26px] font-bold sm:text-[32px]">
            {cat && !p.q ? (
              <span className={cn("grid size-10 place-items-center rounded-xl", cat.tint)}>
                <cat.icon className="size-5" aria-hidden />
              </span>
            ) : null}
            {heading}
          </h1>
          {result ? (
            <p className="text-muted-foreground">
              {result.total.toLocaleString()} {result.total === 1 ? "listing" : "listings"}
              {p.q && cat ? ` in ${cat.label}` : ""}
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
        <>
          <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
            {result.items.map((l) => (
              <ListingCard key={l.id} listing={l} />
            ))}
          </div>
          {page > 0 || result.hasMore ? (
            <nav aria-label="Pages" className="flex items-center justify-center gap-3">
              {page > 0 ? (
                <Link href={withParams(p, { page: page > 1 ? String(page - 1) : undefined })} className={buttonVariants({ variant: "outline" })}>
                  <ChevronLeft data-icon="inline-start" /> Previous
                </Link>
              ) : null}
              <span className="text-sm text-muted-foreground">Page {page + 1}</span>
              {result.hasMore ? (
                <Link href={withParams(p, { page: String(page + 1) })} className={buttonVariants({ variant: "outline" })}>
                  Next <ChevronRight data-icon="inline-end" />
                </Link>
              ) : null}
            </nav>
          ) : null}
        </>
      )}
    </>
  );
}
