import { ArrowRight, BadgeCheck, ShieldCheck, Truck, WifiOff } from "lucide-react";
import Link from "next/link";
import { Suspense } from "react";
import { Empty } from "@/components/market/bits";
import { ListingCard, ListingGridSkeleton } from "@/components/market/listing-card";
import { ListingFeed } from "@/components/market/listing-feed";
import { SearchBar } from "@/components/market/search-bar";
import { CategoryIcon } from "@/components/market/category-icon";
import { tintAt, type Category } from "@/lib/categories";
import { categories, latestListings, search } from "@/lib/server/public-api";

const tries = ["iPhone", "Sneakers", "Laptop", "Fridge", "PS5", "Baby stroller"];

export default function Home() {
  return (
    <>
      <section className="relative overflow-hidden bg-forest text-white">
        <div aria-hidden className="pointer-events-none absolute -top-48 -right-32 size-[30rem] rounded-full bg-leaf/45 blur-3xl" />
        <div aria-hidden className="pointer-events-none absolute -bottom-40 -left-24 size-[22rem] rounded-full bg-sun/15 blur-3xl" />
        <div className="relative mx-auto grid max-w-7xl justify-items-center gap-5 px-4 pt-10 pb-24 text-center sm:px-6 sm:pt-14 sm:pb-28">
          <SearchBar size="hero" />
          <p className="flex flex-wrap justify-center gap-x-3 gap-y-1 text-sm text-white/70">
            <span>Try:</span>
            {tries.map((t) => (
              <Link key={t} href={`/search?q=${encodeURIComponent(t)}`} className="font-semibold text-white/90 underline-offset-4 hover:text-sun hover:underline">
                {t}
              </Link>
            ))}
          </p>
          <div className="mt-4 grid max-w-3xl gap-3">
            <h1 className="text-[34px] font-bold sm:text-[48px]">
              Kova<span className="text-sun">.</span> Shop from verified sellers.
            </h1>
            <p className="text-lg text-white/80">Your money waits until your order arrives.</p>
          </div>
          <ul className="flex flex-wrap justify-center gap-2 text-sm">
            {[
              { icon: BadgeCheck, text: "ID-verified sellers" },
              { icon: ShieldCheck, text: "Payment held until delivery" },
              { icon: Truck, text: "Not shipped in time? Auto refund" },
            ].map((t) => (
              <li key={t.text} className="flex items-center gap-1.5 rounded-full bg-white/10 px-3 py-1.5 font-semibold">
                <t.icon className="size-4 text-sun" aria-hidden /> {t.text}
              </li>
            ))}
          </ul>
        </div>
      </section>

      <div className="mx-auto grid max-w-7xl gap-10 px-4 sm:px-6">
        <section aria-labelledby="categories" className="relative -mt-14 rounded-[2rem] bg-card p-4 shadow-[0_24px_60px_-30px_rgba(11,59,44,0.45)] ring-1 ring-black/5 sm:p-6">
          <h2 id="categories" className="sr-only">
            Categories
          </h2>
          <Suspense fallback={<CategoryTiles tree={null} />}>
            <CategoriesWithCounts />
          </Suspense>
        </section>

        <section aria-labelledby="latest" className="grid gap-5">
          <SectionHead id="latest" title="Just listed" href="/search?sort=NEWEST" />
          <Suspense fallback={<ListingGridSkeleton count={10} />}>
            <Latest />
          </Suspense>
        </section>

        <Suspense fallback={null}>
          <Shelves />
        </Suspense>
      </div>
    </>
  );
}

function SectionHead({ id, title, href, count }: { id?: string; title: string; href: string; count?: number }) {
  return (
    <div className="flex items-end justify-between gap-3">
      <h2 id={id} className="text-[24px] font-bold sm:text-[30px]">
        {title}
        {count ? <span className="ml-2 align-middle font-sans text-base font-semibold text-muted-foreground">{count.toLocaleString()} for sale</span> : null}
      </h2>
      <Link href={href} className="flex shrink-0 items-center gap-1 text-sm font-semibold text-primary hover:underline">
        See all <ArrowRight className="size-4" aria-hidden />
      </Link>
    </div>
  );
}

async function CategoriesWithCounts() {
  return <CategoryTiles tree={await categories()} />;
}

/** One tile per top-level category; null = still loading (or the API is down): placeholder tiles. */
function CategoryTiles({ tree }: { tree: Category[] | null }) {
  if (!tree) {
    return (
      <ul className="grid grid-cols-3 gap-2 sm:grid-cols-4 lg:grid-cols-6 sm:gap-3" aria-hidden>
        {Array.from({ length: 12 }, (_, i) => (
          <li key={i} className="grid justify-items-center gap-2 p-3">
            <span className="size-14 animate-pulse rounded-2xl bg-muted sm:size-16" />
            <span className="h-3.5 w-20 animate-pulse rounded bg-muted" />
          </li>
        ))}
      </ul>
    );
  }
  return (
    <ul className="grid grid-cols-3 gap-2 sm:grid-cols-4 lg:grid-cols-6 sm:gap-3">
      {tree.map((c, i) => (
          <li key={c.slug}>
            <Link href={`/search?category=${c.slug}`} className="group grid h-full justify-items-center gap-2 rounded-2xl p-3 text-center transition-colors hover:bg-muted">
              <span className={`grid size-14 place-items-center rounded-2xl transition-transform group-hover:-translate-y-0.5 sm:size-16 ${tintAt(i)}`}>
                <CategoryIcon icon={c.icon} className="size-7" />
              </span>
              <span className="text-[13px] leading-tight font-semibold sm:text-sm">{c.name}</span>
              <span className="text-xs text-muted-foreground">{`${c.liveListings.toLocaleString()} ads`}</span>
            </Link>
          </li>
      ))}
    </ul>
  );
}

async function Latest() {
  const first = await latestListings();
  if (!first) {
    return (
      <Empty icon={WifiOff} title="Listings didn't load">
        We couldn&apos;t reach Kova just now. Refresh the page in a moment.
      </Empty>
    );
  }
  return <ListingFeed first={first} />;
}

/** A row for each of the three busiest categories. */
async function Shelves() {
  const list = await categories();
  const top = (list ?? []).filter((c) => c.liveListings > 0 && c.slug !== "other").sort((a, b) => b.liveListings - a.liveListings).slice(0, 3);
  const shelves = await Promise.all(top.map(async (c) => ({ c, page: await search({ category: c.slug, sort: "NEWEST", limit: "6" }) })));
  return shelves
    .filter((s) => s.page?.items.length)
    .map(({ c, page }) => (
      <section key={c.slug} aria-labelledby={`shelf-${c.slug}`} className="grid gap-5">
        <SectionHead id={`shelf-${c.slug}`} title={c.name} href={`/search?category=${c.slug}`} count={c.liveListings} />
        <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-6">
          {page!.items.map((l) => (
            <ListingCard key={l.id} listing={l} />
          ))}
        </div>
      </section>
    ));
}
