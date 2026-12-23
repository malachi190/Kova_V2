"use client";

import { useQuery } from "@tanstack/react-query";
import { BadgeCheck, Check, ChevronRight, Minus, PackageX, PencilLine, Plus, ShieldCheck, ShoppingBag, ShoppingCart, Truck } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert } from "@/components/form";
import { Card, Empty, Facts, Pill } from "@/components/market/bits";
import { MessageButton } from "@/components/market/message-button";
import { Photo } from "@/components/market/photo";
import { Rating, TrustedBadge } from "@/components/market/stars";
import { ReportListing } from "@/components/market/report-listing";
import { PageLoading } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { useCart, useSetCartItem } from "@/lib/api/cart";
import { api, describe } from "@/lib/api/client";
import { useMe, useVendorProfile } from "@/lib/api/queries";
import { useAuth } from "@/lib/auth/auth-provider";
import { conditionLabel, naira, type Schemas } from "@/lib/format";

type Listing = Schemas["ListingDetail"];

/** A listing that the public API doesn't show (draft, paused): only its seller can open it. */
export function PrivateListing({ id }: { id: string }) {
  const { session } = useAuth();
  const q = useQuery({
    queryKey: ["listing", id, "private"],
    enabled: !!session,
    queryFn: async () => {
      const { data, response } = await api.GET("/api/v1/listings/{id}", { params: { path: { id } } });
      return response.ok ? data! : null;
    },
  });
  if (session === undefined || (session && q.isLoading)) return <PageLoading />;
  if (!q.data) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-16 sm:px-6">
        <Empty icon={PackageX} title="This listing isn't available">
          It may have sold out or been taken down. <Link href="/" className="font-semibold text-primary underline">See what&apos;s new</Link>
        </Empty>
      </div>
    );
  }
  return <ListingView listing={q.data} />;
}

export function ListingView({ listing, trust }: { listing: Listing; trust?: Schemas["StoreTrust"] | null }) {
  const [shown, setShown] = useState(0);
  const photo = listing.photos[shown] ?? listing.photos[0];
  const cat = listing.category;
  const mine = useIsMine(listing);
  return (
    <div className="mx-auto grid max-w-7xl gap-x-8 gap-y-5 px-4 py-6 sm:px-6 lg:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)] lg:py-8">
      <nav aria-label="Breadcrumb" className="flex min-w-0 items-center gap-1.5 text-sm text-muted-foreground lg:col-span-2">
        <Link href="/" className="hover:text-foreground">
          Home
        </Link>
        <ChevronRight className="size-3.5 shrink-0" aria-hidden />
        {cat.parentSlug ? (
          <>
            <Link href={`/search?category=${cat.parentSlug}`} className="shrink-0 hover:text-foreground max-sm:hidden">
              {cat.parentName}
            </Link>
            <ChevronRight className="size-3.5 shrink-0 max-sm:hidden" aria-hidden />
          </>
        ) : null}
        <Link href={`/search?category=${cat.slug}`} className="shrink-0 hover:text-foreground">
          {cat.name}
        </Link>
        <ChevronRight className="size-3.5 shrink-0" aria-hidden />
        <span className="truncate text-foreground">{listing.title}</span>
      </nav>
      <div className="grid content-start gap-3">
        <Photo src={photo?.url} alt={listing.title} className="aspect-square w-full rounded-3xl" />
        {listing.photos.length > 1 ? (
          <div className="flex gap-2 overflow-x-auto pb-1">
            {listing.photos.map((p, i) => (
              <button
                key={p.id}
                type="button"
                onClick={() => setShown(i)}
                aria-label={`Photo ${i + 1}`}
                className={cn("size-18 shrink-0 overflow-hidden rounded-2xl ring-2 ring-transparent transition", i === shown && "ring-primary")}
              >
                <Photo src={p.thumbUrl} alt="" className="size-full" />
              </button>
            ))}
          </div>
        ) : null}
      </div>

      <div className="grid content-start gap-5">
        <div className="grid gap-3">
          <div className="flex flex-wrap gap-2">
            <Pill tone="mint">{conditionLabel[listing.condition]}</Pill>
            {listing.status !== "ACTIVE" ? <Pill tone={listing.status === "SOLD_OUT" ? "forest" : "sun"}>{statusText[listing.status]}</Pill> : null}
          </div>
          <h1 className="text-[28px] font-bold sm:text-[34px]">{listing.title}</h1>
          <p className="font-display text-3xl font-bold text-forest">{naira(listing.priceKobo)}</p>
        </div>

        <BuyBox listing={listing} />

        <Card className="grid gap-3">
          <div className="flex items-center gap-3">
            <span className="grid size-11 place-items-center rounded-2xl bg-forest font-display font-bold text-sun uppercase">{listing.store.name.charAt(0)}</span>
            <div className="grid gap-0.5">
              <span className="flex flex-wrap items-center gap-2">
                <Link href={`/stores/${listing.store.id}`} className="font-bold hover:underline">
                  {listing.store.name}
                </Link>
                {trust?.trusted ? <TrustedBadge /> : null}
              </span>
              {trust?.rating != null ? (
                <Link href={`/stores/${listing.store.id}#reviews`} className="text-sm text-muted-foreground hover:underline">
                  <Rating rating={trust.rating} reviews={trust.reviews} />
                </Link>
              ) : null}
              <span className="flex items-center gap-1 text-sm text-muted-foreground">
                <BadgeCheck className="size-4 text-leaf" aria-hidden /> Verified seller · {listing.store.completedOrders} completed{" "}
                {listing.store.completedOrders === 1 ? "order" : "orders"}
              </span>
            </div>
          </div>
          <Facts
            rows={[
              ["Ships from", `${listing.city}, ${listing.state}`],
              ["Ships within", `${listing.deliveryDays} ${listing.deliveryDays === 1 ? "day" : "days"} of payment`],
              ...(trust?.onTimePercent != null ? [["Ships on time", `${trust.onTimePercent}% of orders`] as [string, string]] : []),
              ["In stock", listing.stock],
            ]}
          />
        </Card>

        <section className="grid gap-2">
          <h2 className="text-lg font-bold">About this item</h2>
          <p className="whitespace-pre-line text-foreground/85">{listing.description}</p>
        </section>

        {mine ? null : <ReportListing listingId={listing.id} />}
      </div>
    </div>
  );
}

const statusText: Record<Listing["status"], string> = {
  DRAFT: "Draft: only you can see it",
  ACTIVE: "Live",
  PAUSED: "Paused",
  SOLD_OUT: "Sold out",
  REMOVED: "Removed",
};

/** Is the signed-in person the seller of this listing? */
function useIsMine(listing: Listing) {
  const me = useMe();
  const store = useVendorProfile(me.data?.roles.includes("VENDOR") ?? false);
  return !!store.data && store.data.id === listing.vendorId;
}

function AddToCart({ listing, quantity }: { listing: Listing; quantity: number }) {
  const { session } = useAuth();
  const cart = useCart();
  const setItem = useSetCartItem();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inCart = cart.data?.sellers.flatMap((s) => s.items).find((i) => i.listingId === listing.id)?.quantity ?? 0;
  const outline = buttonVariants({ variant: "outline", size: "lg", className: "w-full" });

  if (!session) {
    return (
      <Link href={`/login?next=${encodeURIComponent(`/listings/${listing.id}`)}`} className={outline}>
        <ShoppingCart data-icon="inline-start" /> Add to cart
      </Link>
    );
  }
  if (inCart === quantity) {
    return (
      <Link href="/cart" className={outline}>
        <Check data-icon="inline-start" /> In your cart. Go to cart
      </Link>
    );
  }
  return (
    <>
      <Button
        variant="outline"
        size="lg"
        className="w-full"
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          const problem = await setItem(listing.id, quantity);
          setBusy(false);
          setError(problem ? describe(problem) : null);
        }}
      >
        <ShoppingCart data-icon="inline-start" /> {inCart ? `Change to ${quantity} in cart` : "Add to cart"}
      </Button>
      <ErrorAlert message={error} />
    </>
  );
}

function BuyBox({ listing }: { listing: Listing }) {
  const { session } = useAuth();
  const mine = useIsMine(listing);
  const [qty, setQty] = useState(1);
  const max = Math.min(10, listing.stock);
  const available = listing.status === "ACTIVE" && listing.stock > 0;

  const quote = useQuery({
    queryKey: ["quote", listing.id, qty],
    enabled: available && !mine,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/orders/quote", { params: { query: { listingId: listing.id, quantity: qty } } });
      if (error) throw error;
      return data;
    },
  });

  if (mine) {
    return (
      <Card className="grid gap-3 bg-mint/50">
        <p className="font-semibold">This is your listing.</p>
        <Link href={`/seller/listings/${listing.id}`} className={buttonVariants({ className: "w-full" })}>
          <PencilLine data-icon="inline-start" />
          Manage listing
        </Link>
      </Card>
    );
  }
  if (!available) {
    return (
      <Card className="flex items-center gap-3">
        <PackageX className="size-5 text-muted-foreground" aria-hidden />
        <p className="text-muted-foreground">{listing.status === "SOLD_OUT" || listing.stock === 0 ? "Sold out for now." : "Not for sale right now."}</p>
      </Card>
    );
  }
  const checkout = `/checkout/${listing.id}?qty=${qty}`;
  return (
    <Card className="grid gap-4">
      <div className="flex items-center justify-between gap-3">
        <span className="font-semibold">Quantity</span>
        <div className="flex items-center gap-1 rounded-full bg-muted p-1">
          <Button variant="ghost" size="icon-sm" aria-label="One less" disabled={qty <= 1} onClick={() => setQty((q) => q - 1)}>
            <Minus />
          </Button>
          <span className="w-8 text-center font-bold tabular-nums">{qty}</span>
          <Button variant="ghost" size="icon-sm" aria-label="One more" disabled={qty >= max} onClick={() => setQty((q) => q + 1)}>
            <Plus />
          </Button>
        </div>
      </div>
      {quote.data ? (
        <Facts
          rows={[
            [qty > 1 ? `${qty} × ${naira(listing.priceKobo)}` : "Price", naira(quote.data.priceKobo)],
            ["Kova protection fee", naira(quote.data.serviceFeeKobo)],
            ["You pay", <span key="t" className="font-display text-lg">{naira(quote.data.totalKobo)}</span>],
          ]}
        />
      ) : (
        <div className="h-[132px] animate-pulse rounded-2xl bg-muted" />
      )}
      <Link href={session ? checkout : `/login?next=${encodeURIComponent(checkout)}`} className={buttonVariants({ size: "lg", className: "w-full" })}>
        <ShoppingBag data-icon="inline-start" className="size-5" />
        Buy now
      </Link>
      <AddToCart listing={listing} quantity={qty} />
      <MessageButton listingId={listing.id} label="Message seller" className="h-12 w-full" />
      <ul className="grid gap-2 text-sm text-muted-foreground">
        <li className="flex gap-2">
          <ShieldCheck className="size-4 shrink-0 text-leaf" aria-hidden />
          Kova holds your money until you confirm delivery.
        </li>
        <li className="flex gap-2">
          <Truck className="size-4 shrink-0 text-leaf" aria-hidden />
          Not shipped in time? You get your money back automatically.
        </li>
      </ul>
    </Card>
  );
}
