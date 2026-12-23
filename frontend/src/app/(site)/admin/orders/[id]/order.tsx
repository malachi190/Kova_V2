"use client";

import { useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, ArrowLeft, CreditCard, ExternalLink, History, LockKeyholeOpen, Mail, MapPin, Receipt, Store } from "lucide-react";
import { useState } from "react";
import Link from "next/link";
import { Card, Facts, Pill, StatusPill } from "@/components/market/bits";
import { OrderItems } from "@/components/market/order-view";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { shippedHow } from "@/components/market/delivery";
import { Button, buttonVariants } from "@/components/ui/button";
import { useAdminOrder } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { naira, orderStatus, when } from "@/lib/format";

/** After 5 wrong delivery codes: let the rider or seller try again. Check with the buyer first. */
function UnlockCode({ id }: { id: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function unlock() {
    if (!window.confirm("Unlock code entry? Check with the buyer first that they're expecting the delivery.")) return;
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/admin/orders/{id}/unlock-delivery-code", { params: { path: { id } } });
    setBusy(false);
    if (error || !data) return setError(describe(error));
    queryClient.setQueryData(["admin", "order", id], data);
    void queryClient.invalidateQueries({ queryKey: ["admin", "order", id] });
  }
  return (
    <div className="grid gap-2 rounded-2xl bg-destructive/10 p-3">
      <p className="text-sm text-destructive">Code entry is locked after 5 wrong codes. The buyer can still tap &ldquo;I&apos;ve received it&rdquo;.</p>
      <Button variant="outline" size="sm" className="justify-self-start" onClick={unlock} disabled={busy}>
        <LockKeyholeOpen data-icon="inline-start" /> Unlock code entry
      </Button>
      {error ? <p role="alert" className="text-sm text-destructive">{error}</p> : null}
    </div>
  );
}

/** One order as an admin sees it: money (including Paystack's fee), both people, delivery and every status change. */
export function AdminOrder({ id }: { id: string }) {
  const q = useAdminOrder(id);
  if (q.isLoading) return <PageLoading />;
  if (!q.data) return <p className="text-destructive">{describe(q.error)}</p>;
  const { order: o, buyerEmail, paidAmountKobo, paystackFeeKobo, paymentFlag, history } = q.data;
  const d = o.delivery;

  return (
    <div className="grid animate-rise gap-6">
      <Link href="/admin/orders" className="flex w-fit items-center gap-1.5 text-sm font-semibold text-primary hover:underline">
        <ArrowLeft className="size-4" aria-hidden /> All orders
      </Link>

      <div className="flex flex-wrap items-center gap-4">
        <Photo src={o.coverUrl} alt="" className="size-20 shrink-0 rounded-2xl" />
        <div className="grid min-w-0 flex-1 gap-1">
          <h1 className="text-[24px] font-bold sm:text-[28px]">
            {o.quantity > 1 ? `${o.quantity} × ` : ""}
            {o.title}
          </h1>
          <p className="text-muted-foreground">
            {o.ref} · placed {when(o.createdAt)}
          </p>
        </div>
        <StatusPill status={o.status} />
      </div>

      {o.items.length > 1 ? (
        <Card>
          <OrderItems order={o} />
        </Card>
      ) : null}

      {paymentFlag || o.refund?.status === "FAILED" ? (
        <Card className="flex flex-wrap items-center gap-3 bg-sun/30">
          <AlertTriangle className="size-5 text-forest" aria-hidden />
          <p className="flex-1 font-semibold">
            {paymentFlag ? "This payment is held: the amount paid didn't match the order." : "Paystack couldn't complete this refund."}
          </p>
          <Link href="/admin/payments" className={buttonVariants({ size: "sm" })}>
            <CreditCard data-icon="inline-start" /> Go to Payments
          </Link>
        </Card>
      ) : null}

      <div className="grid gap-4 lg:grid-cols-2">
        <Card className="grid gap-3">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Receipt className="size-5" aria-hidden /> Money
          </h2>
          <Facts
            rows={[
              ["Item price", naira(o.priceKobo)],
              ["Kova service fee", naira(o.serviceFeeKobo)],
              ["Order total", naira(o.totalKobo)],
              ["Buyer paid", o.paidAt ? naira(paidAmountKobo) : "Not paid"],
              ["Paystack fee", paystackFeeKobo ? naira(paystackFeeKobo) : "—"],
              ...(o.refund ? ([["Refund", `${naira(o.refund.amountKobo)} · ${o.refund.status.toLowerCase()}`]] as [string, string][]) : []),
            ]}
          />
        </Card>

        <Card className="grid gap-3">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Store className="size-5" aria-hidden /> People
          </h2>
          <Facts
            rows={[
              [
                "Buyer",
                buyerEmail ? (
                  <a href={`mailto:${buyerEmail}`} className="inline-flex items-center gap-1 text-primary hover:underline">
                    <Mail className="size-3.5" aria-hidden /> {buyerEmail}
                  </a>
                ) : (
                  "Unknown"
                ),
              ],
              ["Seller", o.storeName],
              [
                "Listing",
                <Link key="l" href={`/listings/${o.listingId}`} className="inline-flex items-center gap-1 text-primary hover:underline">
                  Open listing <ExternalLink className="size-3.5" aria-hidden />
                </Link>,
              ],
            ]}
          />
        </Card>

        {d ? (
          <Card className="grid gap-3">
            <h2 className="flex items-center gap-2 text-lg font-bold">
              <MapPin className="size-5" aria-hidden /> Delivery
            </h2>
            <Facts
              rows={[
                ["Name", d.name],
                ["Phone", d.phone],
                ["Address", `${d.address}, ${d.city}, ${d.state}`],
                ...(d.note ? ([["Note", d.note]] as [string, string][]) : []),
                ...(o.shipBy ? ([["Ship by", when(o.shipBy)]] as [string, string][]) : []),
                ...(shippedHow(o.shipping) ? ([["Shipped", shippedHow(o.shipping)]] as [string, string][]) : []),
                ...(o.shipping.expectedBy ? ([["Expected by", when(o.shipping.expectedBy)]] as [string, string][]) : []),
                ...(o.trackingNote ? ([["Seller's note", o.trackingNote]] as [string, string][]) : []),
                ...(o.shipping.deliveredAt
                  ? ([["Delivered", `${when(o.shipping.deliveredAt)} · ${o.shipping.deliveredVia === "BUYER" ? "buyer confirmed" : o.shipping.deliveredVia === "SELLER" ? "code entered by seller" : "code entered on rider link"}`]] as [string, string][])
                  : []),
                ...(o.shipping.codeAttempts ? ([["Wrong codes", `${o.shipping.codeAttempts}${o.shipping.codeLocked ? " · locked" : ""}`]] as [string, string][]) : []),
              ]}
            />
            {o.shipping.codeLocked && o.status === "SHIPPED" ? <UnlockCode id={o.id} /> : null}
          </Card>
        ) : null}

        <Card className="grid content-start gap-3">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <History className="size-5" aria-hidden /> History
          </h2>
          <ol className="grid gap-3">
            {history.map((e, i) => (
              <li key={i} className="grid gap-0.5 border-l-2 border-leaf pl-3">
                <span className="font-semibold">
                  {e.from ? `${orderStatus[e.from].label} → ` : ""}
                  {orderStatus[e.to].label}
                </span>
                <span className="text-sm text-muted-foreground">
                  {when(e.at)} · by {e.actor.toLowerCase()}
                </span>
                {e.reason ? <span className="text-sm">{e.reason}</span> : null}
              </li>
            ))}
          </ol>
          {o.paymentHeld ? <Pill tone="sun">Payment held</Pill> : null}
        </Card>
      </div>
    </div>
  );
}
