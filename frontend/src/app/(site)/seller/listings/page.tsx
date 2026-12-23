"use client";

import { ChevronRight, Package, Plus } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { cn } from "cn";
import { Empty, PageTitle, Pill } from "@/components/market/bits";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { useMyListings } from "@/lib/api/seller";
import { listingStatus as statusPill, naira, type Schemas } from "@/lib/format";
import { SellerOnly } from "@/components/gates";

type Status = Schemas["ListingDetail"]["status"];
const filters: { label: string; match: Status[] | null }[] = [
  { label: "All", match: null },
  { label: "Live", match: ["ACTIVE"] },
  { label: "Drafts", match: ["DRAFT"] },
  { label: "Paused", match: ["PAUSED"] },
  { label: "Sold out", match: ["SOLD_OUT"] },
];

function SellerListingsContent() {
  const listings = useMyListings();
  const [filter, setFilter] = useState(0);
  if (listings.isLoading) return <PageLoading />;
  const all = (listings.data ?? []).filter((l) => l.status !== "REMOVED");
  const shown = filters[filter].match ? all.filter((l) => filters[filter].match!.includes(l.status)) : all;

  return (
    <div className="grid animate-rise gap-6">
      <PageTitle
        title="Listings"
        actions={
          <Link href="/seller/listings/new" className={buttonVariants()}>
            <Plus data-icon="inline-start" /> New listing
          </Link>
        }
      >
        Drafts are only visible to you until you publish them.
      </PageTitle>
      {all.length === 0 ? (
        <Empty icon={Package} title="List your first item">
          <p className="mb-4">Add photos, a price and how fast you ship. It takes about two minutes.</p>
          <Link href="/seller/listings/new" className={buttonVariants()}>
            <Plus data-icon="inline-start" /> New listing
          </Link>
        </Empty>
      ) : (
        <>
          <div className="flex gap-1 overflow-x-auto">
            {filters.map((f, i) => (
              <button
                key={f.label}
                type="button"
                onClick={() => setFilter(i)}
                className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", i === filter ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
              >
                {f.label}
              </button>
            ))}
          </div>
          <ul className="grid gap-2">
            {shown.map((l) => (
              <li key={l.id}>
                <Link href={`/seller/listings/${l.id}`} className="flex items-center gap-4 rounded-3xl bg-card p-3 pr-4 ring-1 ring-black/5 hover:bg-mint/40">
                  <Photo src={l.photos[0]?.thumbUrl} alt="" className="size-16 shrink-0 rounded-2xl" />
                  <div className="grid min-w-0 flex-1 gap-1">
                    <span className="truncate font-semibold">{l.title}</span>
                    <span className="text-sm text-muted-foreground">
                      {naira(l.priceKobo)} · {l.stock} in stock
                    </span>
                  </div>
                  <Pill tone={statusPill[l.status].tone}>{statusPill[l.status].label}</Pill>
                  <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden />
                </Link>
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}

export default function SellerListings() {
  return (
    <SellerOnly>
      <SellerListingsContent />
    </SellerOnly>
  );
}
