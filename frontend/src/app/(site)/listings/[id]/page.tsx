import type { Metadata } from "next";
import { Suspense } from "react";
import { PageLoading } from "@/components/require-auth";
import { ListingView, PrivateListing } from "@/components/market/listing-view";
import { listing } from "@/lib/server/public-api";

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
  return l ? <ListingView listing={l} /> : <PrivateListing id={id} />;
}
