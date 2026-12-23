"use client";

import { useQuery } from "@tanstack/react-query";
import { MapPin } from "lucide-react";
import { useRouter } from "next/navigation";
import { ErrorAlert } from "@/components/form";
import { Card, Facts } from "@/components/market/bits";
import { DeliveryForm } from "@/components/market/delivery-form";
import { EscrowNote } from "@/components/market/escrow-note";
import { Photo } from "@/components/market/photo";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { api, describe } from "@/lib/api/client";
import { naira, type Schemas } from "@/lib/format";

export function Checkout({ listingId, quantity }: { listingId: string; quantity: number }) {
  return (
    <RequireAuth>
      <BuyNow listingId={listingId} quantity={quantity} />
    </RequireAuth>
  );
}

function BuyNow({ listingId, quantity }: { listingId: string; quantity: number }) {
  const router = useRouter();
  const listing = useQuery({
    queryKey: ["listing", listingId],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/listings/{id}", { params: { path: { id: listingId } } });
      if (error) throw error;
      return data;
    },
  });
  const quote = useQuery({
    queryKey: ["quote", listingId, quantity],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/orders/quote", { params: { query: { listingId, quantity } } });
      if (error) throw error;
      return data;
    },
  });

  async function pay(delivery: Schemas["AddressRequest"]): Promise<string | null> {
    const { data: order, error } = await api.POST("/api/v1/orders", { body: { listingId, quantity, delivery } });
    if (!order) return describe(error);
    if (order.checkoutUrl) window.location.assign(order.checkoutUrl);
    else router.push(`/orders/${order.id}`); // Paystack didn't answer: the order exists and can be paid from its page
    return null;
  }

  if (listing.isLoading) return <PageLoading />;
  if (!listing.data) {
    return <p className="mx-auto max-w-2xl px-4 py-16 text-lg sm:px-6">This item isn&apos;t available any more.</p>;
  }
  const l = listing.data;

  return (
    <div className="mx-auto grid max-w-5xl animate-rise gap-8 px-4 py-10 sm:px-6 lg:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)]">
      <DeliveryForm totalKobo={quote.data?.totalKobo} onPay={pay} />

      <aside className="grid content-start gap-4">
        <Card className="grid gap-4">
          <div className="flex gap-4">
            <Photo src={l.photos[0]?.thumbUrl} alt={l.title} className="size-20 shrink-0 rounded-2xl" />
            <div className="grid content-start gap-1">
              <p className="line-clamp-2 font-semibold">{l.title}</p>
              <p className="flex items-center gap-1 text-sm text-muted-foreground">
                <MapPin className="size-3.5" aria-hidden /> {l.store.name}
              </p>
            </div>
          </div>
          {quote.data ? (
            <Facts
              rows={[
                [quantity > 1 ? `${quantity} × ${naira(l.priceKobo)}` : "Price", naira(quote.data.priceKobo)],
                ["Kova protection fee", naira(quote.data.serviceFeeKobo)],
                ["Total", <span key="t" className="font-display text-lg">{naira(quote.data.totalKobo)}</span>],
              ]}
            />
          ) : (
            <ErrorAlert message={quote.error ? describe(quote.error) : null} />
          )}
        </Card>
        <EscrowNote who={l.store.name} />
      </aside>
    </div>
  );
}
