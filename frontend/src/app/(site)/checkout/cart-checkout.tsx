"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Card, Facts } from "@/components/market/bits";
import { DeliveryForm } from "@/components/market/delivery-form";
import { EscrowNote } from "@/components/market/escrow-note";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { cartKey, useCart } from "@/lib/api/cart";
import { api, describe } from "@/lib/api/client";
import { naira, type Schemas } from "@/lib/format";

/** Pays for the whole cart at once. The total shown is sent along, so nobody pays a price they didn't see. */
export function CartCheckout() {
  const router = useRouter();
  const queryClient = useQueryClient();
  const cart = useCart();
  const [placed, setPlaced] = useState(false);
  const c = cart.data;
  const usable = !!c?.ready;

  // Empty, or something sold out meanwhile: the cart page explains it.
  useEffect(() => {
    if (c && !usable && !placed) router.replace("/cart");
  }, [c, usable, placed, router]);

  if (!c || (!usable && !placed)) return <PageLoading />;

  async function pay(delivery: Schemas["AddressRequest"]): Promise<string | null> {
    const { data, error } = await api.POST("/api/v1/cart/checkout", { body: { delivery, totalKobo: c!.totalKobo } });
    if (!data) {
      void queryClient.invalidateQueries({ queryKey: cartKey });
      return describe(error);
    }
    setPlaced(true);
    if (data.checkoutUrl) window.location.assign(data.checkoutUrl);
    else router.push(data.orders.length > 1 ? `/checkouts/${data.id}` : `/orders/${data.orders[0].id}`);
    return null;
  }

  return (
    <div className="mx-auto grid max-w-5xl animate-rise gap-8 px-4 py-10 sm:px-6 lg:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)]">
      <DeliveryForm totalKobo={c.totalKobo} onPay={pay} />
      <aside className="grid content-start gap-4">
        <Card className="grid gap-5">
          {c.sellers.map((s) => (
            <div key={s.vendorId} className="grid gap-3">
              <span className="text-sm font-bold text-muted-foreground">{s.storeName}</span>
              {s.items.map((i) => (
                <div key={i.listingId} className="flex items-center gap-3">
                  <Photo src={i.coverUrl} alt="" className="size-12 shrink-0 rounded-xl" />
                  <span className="line-clamp-2 min-w-0 flex-1 text-sm font-semibold">
                    {i.quantity > 1 ? `${i.quantity} × ` : ""}
                    {i.title}
                  </span>
                  <span className="text-sm font-semibold">{naira(i.priceKobo)}</span>
                </div>
              ))}
            </div>
          ))}
          <Facts
            rows={[
              ["Items", naira(c.priceKobo)],
              ["Kova protection fee", naira(c.serviceFeeKobo)],
              ["Total", <span key="t" className="font-display text-lg">{naira(c.totalKobo)}</span>],
            ]}
          />
        </Card>
        <EscrowNote who={c.sellers.length > 1 ? "Each seller" : c.sellers[0]?.storeName} />
      </aside>
    </div>
  );
}
