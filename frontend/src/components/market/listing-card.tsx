import { MapPin } from "lucide-react";
import Link from "next/link";
import { Photo } from "@/components/market/photo";
import { conditionLabel, naira, type Schemas } from "@/lib/format";

export function ListingCard({ listing }: { listing: Schemas["ListingCard"] }) {
  return (
    <Link
      href={`/listings/${listing.id}`}
      className="group grid overflow-hidden rounded-3xl bg-card ring-1 ring-black/5 transition-transform hover:-translate-y-0.5 focus-visible:ring-2 focus-visible:ring-primary"
    >
      <div className="relative aspect-square overflow-hidden">
        <Photo src={listing.coverUrl} alt={listing.title} className="size-full transition-transform duration-500 group-hover:scale-[1.03]" />
        {listing.status === "SOLD_OUT" ? (
          <span className="absolute top-3 left-3 rounded-full bg-forest px-2.5 py-1 text-xs font-bold text-white">Sold out</span>
        ) : null}
      </div>
      <div className="grid gap-1 p-4">
        <h3 className="line-clamp-2 font-sans text-[15px] leading-snug font-semibold">{listing.title}</h3>
        <p className="font-display text-lg font-bold">{naira(listing.priceKobo)}</p>
        <p className="flex items-center gap-1 text-xs text-muted-foreground">
          <MapPin className="size-3.5" aria-hidden />
          {listing.city}, {listing.state} · {conditionLabel[listing.condition]}
        </p>
      </div>
    </Link>
  );
}

export function ListingGridSkeleton({ count = 8 }: { count?: number }) {
  return (
    <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
      {Array.from({ length: count }, (_, i) => (
        <div key={i} className="grid animate-pulse overflow-hidden rounded-3xl bg-card ring-1 ring-black/5">
          <div className="aspect-square bg-muted" />
          <div className="grid gap-2 p-4">
            <div className="h-4 w-4/5 rounded bg-muted" />
            <div className="h-5 w-1/3 rounded bg-muted" />
          </div>
        </div>
      ))}
    </div>
  );
}
