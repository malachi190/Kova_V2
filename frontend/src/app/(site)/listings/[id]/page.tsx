import type { Metadata } from "next";
import { Suspense } from "react";
import { PageLoading } from "@/components/require-auth";
import { ListingView, PrivateListing } from "@/components/market/listing-view";
import { ListingCard } from "@/components/market/listing-card";
import { listing, search, storeTrust } from "@/lib/server/public-api";

export async function generateMetadata({ params }: PageProps<"/listings/[id]">): Promise<Metadata> {
  const l = await listing((await params).id);
  return l ? { title: l.title, description: l.description.slice(0, 160) } : { title: "Listing" };
}

export default function ListingPage({ params }: PageProps<"/listings/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Listing params={params} />
    </Suspense>
  );
}

async function Listing({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const l = await listing(id);
  // Not public (a draft or paused listing): its seller can still open it, signed in.
  if (!l) return <PrivateListing id={id} />;
  return (
    <>
      <ListingView listing={l} trust={await storeTrust(l.store.id)} />
      <Suspense fallback={null}>
        <MoreLikeThis id={l.id} category={l.category.slug} name={l.category.name} />
      </Suspense>
    </>
  );
}

async function MoreLikeThis({ id, category, name }: { id: string; category: string; name: string }) {
  const page = await search({ category, sort: "NEWEST", limit: "11" });
  const items = (page?.items ?? []).filter((i) => i.id !== id && i.status === "ACTIVE").slice(0, 5);
  if (!items.length) return null;
  return (
    <section className="mx-auto grid max-w-7xl gap-5 px-4 pt-6 sm:px-6">
      <h2 className="text-[24px] font-bold">More in {name}</h2>
      <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-5">
        {items.map((i) => (
          <ListingCard key={i.id} listing={i} />
        ))}
      </div>
    </section>
  );
}
