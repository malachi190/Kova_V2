"use client";

import { useQueryClient } from "@tanstack/react-query";
import { CircleCheck, CreditCard, Loader2, PackageX } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { ErrorAlert } from "@/components/form";
import { Card, Empty, PageTitle } from "@/components/market/bits";
import { OrderRows } from "@/components/market/order-list";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { useCheckout } from "@/lib/api/cart";
import { api, describe } from "@/lib/api/client";
import { naira, when } from "@/lib/format";

/** One payment for several sellers: where Paystack sends the buyer back to. Lists the orders it made. */
export function CheckoutStatus({ id, returning }: { id: string; returning: boolean }) {
  const checkout = useCheckout(id);
  const queryClient = useQueryClient();
  const verified = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const c = checkout.data;
  const waiting = c?.orders.some((o) => o.status === "PENDING_PAYMENT") ?? false;
  const held = c?.orders.some((o) => o.paymentHeld) ?? false;

  // Back from Paystack: ask Kova to check now instead of waiting for the webhook.
  useEffect(() => {
    if (!returning || verified.current || !waiting) return;
    verified.current = true;
    void api.POST("/api/v1/checkouts/{id}/verify-payment", { params: { path: { id } } }).then(({ data }) => {
      if (data) queryClient.setQueryData(["checkout", id], data);
      void queryClient.invalidateQueries({ queryKey: ["orders"] });
    });
  }, [returning, waiting, id, queryClient]);

  if (checkout.isLoading) return <PageLoading />;
  if (!c) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-16 sm:px-6">
        <Empty icon={PackageX} title="Payment not found">
          It may belong to another account.
        </Empty>
      </div>
    );
  }

  async function pay() {
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/checkouts/{id}/pay", { params: { path: { id } } });
    if (data?.checkoutUrl) return window.location.assign(data.checkoutUrl);
    setBusy(false);
    setError(describe(error));
  }

  const paid = c.orders.filter((o) => o.paidAt).length > 0;
  return (
    <div className="mx-auto grid max-w-3xl animate-rise gap-6 px-4 py-10 sm:px-6">
      <PageTitle title={paid ? "Payment received" : waiting ? "Almost there" : "This checkout is closed"}>
        {paid
          ? `Kova is holding your money. Each seller ships their part, and is paid only after you confirm it.`
          : waiting
            ? `${c.orders.length} orders, one payment of ${naira(c.totalKobo)}.`
            : "It wasn't paid, so nothing was charged and the items went back on sale."}
      </PageTitle>
      {held ? (
        <Card className="bg-sun/40 font-semibold">The amount we received doesn&apos;t match, so we&apos;ve paused these orders. Our team will contact you.</Card>
      ) : waiting && returning ? (
        <div className="flex items-center gap-3 rounded-3xl bg-sun/50 p-5">
          <Loader2 className="size-5 shrink-0 animate-spin" aria-hidden />
          <p className="font-semibold">Confirming your payment with Paystack… This takes a few seconds.</p>
        </div>
      ) : paid ? (
        <div className="flex items-center gap-3 rounded-3xl bg-forest p-5 text-white">
          <CircleCheck className="size-6 shrink-0 text-sun" aria-hidden />
          <p>We&apos;ve told the sellers. Follow each order below.</p>
        </div>
      ) : null}
      {waiting && !held ? (
        <div className="grid justify-items-start gap-2">
          <Button onClick={pay} disabled={busy} variant={returning ? "outline" : "default"}>
            <CreditCard data-icon="inline-start" /> Pay {naira(c.totalKobo)}
          </Button>
          <span className="text-sm text-muted-foreground">The items are kept for you until {when(c.orders[0].expiresAt)}.</span>
          <ErrorAlert message={error} />
        </div>
      ) : null}
      <OrderRows orders={c.orders} hrefBase="/orders" sub={(o) => `${o.storeName} · ${o.ref}`} />
    </div>
  );
}
