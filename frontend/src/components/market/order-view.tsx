"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertTriangle, ArrowLeft, Ban, CircleCheck, CreditCard, FileText, Flag, Loader2, PackageCheck, PackageX, Truck, X,
} from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { cn } from "cn";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Card, Empty, Facts, Pill, StatusPill } from "@/components/market/bits";
import { CheckWindow, DeliveryCodeCard, SellerDelivery, ShipForm, shippedHow } from "@/components/market/delivery";
import { EvidenceUploader } from "@/components/market/evidence-uploader";
import { MessageButton } from "@/components/market/message-button";
import { Photo } from "@/components/market/photo";
import { ReportPerson } from "@/components/market/report-person";
import { OrderReview } from "@/components/market/reviews";
import { PageLoading } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Select, Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { useOrder } from "@/lib/api/orders";
import { disputeReason, naira, orderStatus, when, type Schemas } from "@/lib/format";

type Order = Schemas["OrderView"];
type Side = "buyer" | "seller";

/** One order, from the buyer's side (/orders/[id]) or the seller's (/seller/orders/[id]). */
export function OrderView({ id, side, returning = false }: { id: string; side: Side; returning?: boolean }) {
  const order = useOrder(id);
  const queryClient = useQueryClient();
  const verified = useRef(false);

  // Back from Paystack: ask Kova to check the payment now instead of waiting for the webhook.
  useEffect(() => {
    if (!returning || verified.current || order.data?.status !== "PENDING_PAYMENT") return;
    verified.current = true;
    void api.POST("/api/v1/orders/{id}/verify-payment", { params: { path: { id } } }).then(({ data }) => {
      if (data) queryClient.setQueryData(["order", id], data);
    });
  }, [returning, order.data?.status, id, queryClient]);

  if (order.isLoading) return <PageLoading />;
  if (!order.data) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-16 sm:px-6">
        <Empty icon={PackageX} title="Order not found">
          It may belong to another account.
        </Empty>
      </div>
    );
  }
  const o = order.data;
  const set = (next: Order) => {
    queryClient.setQueryData(["order", id], next);
    void queryClient.invalidateQueries({ queryKey: side === "buyer" ? ["orders"] : ["seller"] });
  };
  const paid = !!o.paidAt;

  return (
    <div className={cn("grid animate-rise gap-6", side === "buyer" && "mx-auto max-w-5xl px-4 py-8 sm:px-6 lg:py-10")}>
      <Link href={side === "buyer" ? "/orders" : "/seller/orders"} className="flex w-fit items-center gap-1.5 text-sm font-semibold text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> {side === "buyer" ? "Your orders" : "Orders"}
      </Link>

      {returning && o.status === "PENDING_PAYMENT" ? (
        <div className="flex items-center gap-3 rounded-3xl bg-sun/50 p-5">
          <Loader2 className="size-5 shrink-0 animate-spin" aria-hidden />
          <p className="font-semibold">Confirming your payment with Paystack… This takes a few seconds.</p>
        </div>
      ) : null}
      {returning && o.status === "PAID" ? (
        <div className="flex items-center gap-3 rounded-3xl bg-forest p-5 text-white">
          <CircleCheck className="size-6 shrink-0 text-sun" aria-hidden />
          <p>
            <span className="font-bold">Payment received.</span> Kova is holding {naira(o.totalKobo)} until your order arrives.
          </p>
        </div>
      ) : null}

      {side === "buyer" && o.status === "DELIVERED" ? <CheckWindow order={o} /> : null}

      <div className="grid gap-6 lg:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)]">
        <div className="grid content-start gap-6">
          {side === "buyer" ? <DeliveryCodeCard order={o} /> : null}
          <Card className="grid gap-5">
            <div className="flex gap-4">
              <Photo src={o.coverUrl} alt={o.title} className="size-20 shrink-0 rounded-2xl sm:size-24" />
              <div className="grid min-w-0 content-start gap-1.5">
                <div className="flex flex-wrap items-center gap-2">
                  <StatusPill status={o.status} />
                  <span className="text-sm text-muted-foreground">{o.ref}</span>
                </div>
                {o.items.length > 1 ? (
                  <span className="text-lg font-bold">{o.items.length} items</span>
                ) : (
                  <Link href={`/listings/${o.listingId}`} className="line-clamp-2 text-lg font-bold hover:underline">
                    {o.quantity > 1 ? `${o.quantity} × ` : ""}
                    {o.title}
                  </Link>
                )}
                <span className="text-sm text-muted-foreground">{side === "buyer" ? `Sold by ${o.storeName}` : `Ordered ${when(o.createdAt)}`}</span>
              </div>
            </div>
            <OrderItems order={o} />
            <p className="rounded-2xl bg-muted px-4 py-3">{orderStatus[o.status][side]}</p>
            {o.sharedCheckout && o.status === "PENDING_PAYMENT" ? (
              <p className="text-sm text-muted-foreground">
                Part of one payment of {naira(o.sharedCheckout.totalKobo)} for {o.sharedCheckout.orders} orders. Paying or cancelling covers them all.{" "}
                <Link href={`/checkouts/${o.sharedCheckout.id}`} className="font-semibold text-primary hover:underline">
                  See them all
                </Link>
              </p>
            ) : null}
            <Actions order={o} side={side} onChange={set} />
          </Card>

          {o.status === "COMPLETED" ? <OrderReview orderId={o.id} side={side} storeName={o.storeName} /> : null}

          {side === "seller" && o.status === "SHIPPED" ? <SellerDelivery order={o} onChange={set} /> : null}

          {o.status === "DISPUTED" || (o.status === "COMPLETED" && side === "buyer") || o.status === "REFUNDING" || o.status === "REFUNDED" ? (
            <DisputeSummary order={o} side={side} />
          ) : null}

          <Card className="grid gap-3">
            <h2 className="text-lg font-bold">Timeline</h2>
            <Timeline order={o} />
          </Card>
        </div>

        <aside className="grid content-start gap-6">
          <Card className="grid gap-2">
            <h2 className="text-lg font-bold">{side === "buyer" ? "Payment" : "Sale"}</h2>
            <Facts
              rows={
                side === "buyer"
                  ? [
                      [o.quantity > 1 ? `${o.quantity} × ${naira(o.unitPriceKobo)}` : "Price", naira(o.priceKobo)],
                      ["Kova protection fee", naira(o.serviceFeeKobo)],
                      ["Total", naira(o.totalKobo)],
                      ...(o.refund ? [["Refund", `${naira(o.refund.amountKobo)} · ${o.refund.status.toLowerCase()}`] as [string, string]] : []),
                    ]
                  : [
                      [o.quantity > 1 ? `${o.quantity} × ${naira(o.unitPriceKobo)}` : "Price", naira(o.priceKobo)],
                      ["You receive", naira(o.priceKobo)],
                      ["Money", o.paymentHeld ? "Held by Kova" : o.status === "COMPLETED" ? "In your wallet" : paid ? "Returned to buyer" : "Not paid yet"],
                    ]
              }
            />
            {paid ? (
              <Link href={`/orders/${o.id}/receipt`} className={buttonVariants({ variant: "outline", size: "sm", className: "mt-2" })}>
                <FileText data-icon="inline-start" />
                Receipt (PDF)
              </Link>
            ) : null}
          </Card>
          {o.delivery ? (
            <Card className="grid gap-1">
              <h2 className="mb-1 text-lg font-bold">Deliver to</h2>
              <p className="font-semibold">{o.delivery.name}</p>
              <p>{o.delivery.address}</p>
              <p>
                {o.delivery.city}, {o.delivery.state}
              </p>
              <a href={`tel:${o.delivery.phone}`} className="font-semibold text-primary">
                {o.delivery.phone}
              </a>
              {o.delivery.note ? <p className="mt-2 rounded-xl bg-muted px-3 py-2 text-sm">&ldquo;{o.delivery.note}&rdquo;</p> : null}
            </Card>
          ) : side === "seller" ? (
            <Card className="text-sm text-muted-foreground">The delivery address shows here once the buyer has paid.</Card>
          ) : null}
          {paid ? <MessageButton orderId={o.id} label={side === "buyer" ? `Message ${o.storeName}` : "Message the buyer"} /> : null}
          {paid ? (
            <ReportPerson
              context="ORDER"
              contextId={o.id}
              label={side === "buyer" ? "Report this seller" : "Report this buyer"}
              title={side === "buyer" ? `What did ${o.storeName} do?` : "What did the buyer do?"}
            />
          ) : null}
        </aside>
      </div>
    </div>
  );
}

/** The lines of an order with several items; one item needs no list. */
export function OrderItems({ order: o }: { order: Order }) {
  if (o.items.length < 2) return null;
  return (
    <ul className="grid gap-3">
      {o.items.map((i) => (
        <li key={i.listingId} className="flex items-center gap-3">
          <Photo src={i.coverUrl} alt="" className="size-12 shrink-0 rounded-xl" />
          <Link href={`/listings/${i.listingId}`} className="line-clamp-2 min-w-0 flex-1 text-sm font-semibold hover:underline">
            {i.quantity > 1 ? `${i.quantity} × ` : ""}
            {i.title}
          </Link>
          <span className="text-sm font-semibold">{naira(i.priceKobo)}</span>
        </li>
      ))}
    </ul>
  );
}

function Timeline({ order: o }: { order: Order }) {
  const steps: { at?: string | null; label: string; detail?: ReactNode; future?: boolean }[] = [
    { at: o.createdAt, label: "Order placed" },
    o.paidAt ? { at: o.paidAt, label: "Paid, held by Kova" } : o.status === "PENDING_PAYMENT" ? { at: o.expiresAt, label: "Pay before", future: true } : null,
    o.shippedAt
      ? { at: o.shippedAt, label: "Shipped", detail: [shippedHow(o.shipping), o.trackingNote].filter(Boolean).join(" · ") || undefined }
      : o.shipBy && ["PAID", "SHIP_OVERDUE"].includes(o.status)
        ? { at: o.status === "SHIP_OVERDUE" ? o.graceUntil : o.shipBy, label: o.status === "SHIP_OVERDUE" ? "Last chance to ship" : "Ship by", future: true }
        : null,
    o.shipping.expectedBy && o.status === "SHIPPED" ? { at: o.shipping.expectedBy, label: "Expected by", future: true } : null,
    o.shipping.deliveredAt
      ? {
          at: o.shipping.deliveredAt,
          label: "Delivered",
          detail: o.shipping.deliveredVia === "BUYER" ? "Confirmed by the buyer" : o.shipping.deliveredVia === "SELLER" ? "Code entered by the seller" : "Code entered by the rider",
        }
      : null,
    o.autoReleaseAt && (o.status === "SHIPPED" || o.status === "DELIVERED")
      ? { at: o.autoReleaseAt, label: o.status === "DELIVERED" ? "Check window ends: seller paid" : "Seller paid if delivery isn't confirmed", future: true }
      : null,
    o.completedAt ? { at: o.completedAt, label: "Completed: seller paid" } : null,
    o.refund?.requestedAt ? { at: o.refund.requestedAt, label: "Refund started", detail: o.closeReason } : null,
    o.refund?.refundedAt ? { at: o.refund.refundedAt, label: `Refunded ${naira(o.refund.amountKobo)}` } : null,
    !o.refund && o.closeReason && ["CANCELLED", "EXPIRED"].includes(o.status) ? { label: orderStatus[o.status].label, detail: o.closeReason } : null,
  ].filter((s): s is NonNullable<typeof s> => s !== null);
  return (
    <ol className="grid gap-0">
      {steps.map((s, i) => (
        <li key={i} className="relative flex gap-3 pb-4 last:pb-0">
          <span className={cn("relative z-10 mt-1 size-3 shrink-0 rounded-full", s.future ? "border-2 border-leaf bg-card" : "bg-leaf")} />
          {i < steps.length - 1 ? <span className="absolute top-4 left-[5px] h-full w-0.5 bg-border" aria-hidden /> : null}
          <div className="grid">
            <span className={cn("font-semibold", s.future && "text-muted-foreground")}>{s.label}</span>
            {s.at ? <span className="text-sm text-muted-foreground">{when(s.at)}</span> : null}
            {s.detail ? <span className="text-sm">{s.detail}</span> : null}
          </div>
        </li>
      ))}
    </ol>
  );
}

/** The buttons for what this side can do now. Each risky action opens a small confirm panel first. */
function Actions({ order: o, side, onChange }: { order: Order; side: Side; onChange: (o: Order) => void }) {
  const [open, setOpen] = useState<null | "cancel" | "confirm" | "received" | "ship" | "dispute">(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function run<T extends { data?: Order; error?: unknown }>(call: () => Promise<T>) {
    setBusy(true);
    setError(null);
    const { data, error } = await call();
    setBusy(false);
    if (error || !data) return setError(describe(error));
    setOpen(null);
    onChange(data);
  }

  async function pay() {
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/orders/{id}/checkout", { params: { path: { id: o.id } } });
    if (data?.checkoutUrl) return window.location.assign(data.checkoutUrl);
    setBusy(false);
    setError(describe(error));
  }

  const path = { params: { path: { id: o.id } } };
  const buttons: ReactNode[] = [];
  if (side === "buyer") {
    if (o.status === "PENDING_PAYMENT") {
      buttons.push(
        <Button key="pay" onClick={pay} disabled={busy}>
          <CreditCard data-icon="inline-start" /> Pay {naira(o.sharedCheckout?.totalKobo ?? o.totalKobo)}
        </Button>,
      );
    }
    if (o.status === "SHIPPED") {
      buttons.push(
        <Button key="received" onClick={() => setOpen("received")}>
          <PackageCheck data-icon="inline-start" /> I&apos;ve received it
        </Button>,
        <Button key="dispute" variant="outline" onClick={() => setOpen("dispute")}>
          <Flag data-icon="inline-start" /> Report a problem
        </Button>,
      );
    }
    if (o.status === "DELIVERED") {
      buttons.push(
        <Button key="confirm" onClick={() => setOpen("confirm")}>
          <CircleCheck data-icon="inline-start" /> Accept: pay the seller
        </Button>,
        <Button key="dispute" variant="outline" onClick={() => setOpen("dispute")}>
          <Flag data-icon="inline-start" /> Report a problem
        </Button>,
      );
    }
    if (["PENDING_PAYMENT", "PAID", "SHIP_OVERDUE"].includes(o.status)) {
      buttons.push(
        <Button key="cancel" variant="ghost" onClick={() => setOpen("cancel")}>
          <Ban data-icon="inline-start" /> Cancel order
        </Button>,
      );
    }
  } else if (["PAID", "SHIP_OVERDUE"].includes(o.status)) {
    buttons.push(
      <Button key="ship" onClick={() => setOpen("ship")}>
        <Truck data-icon="inline-start" /> Mark as shipped
      </Button>,
      <Button key="cancel" variant="ghost" onClick={() => setOpen("cancel")}>
        <Ban data-icon="inline-start" /> Can&apos;t fulfil it
      </Button>,
    );
  } else if (o.status === "DISPUTED") {
    buttons.push(
      <Link key="d" href="/seller/disputes" className={buttonVariants()}>
        <AlertTriangle data-icon="inline-start" /> Respond to the dispute
      </Link>,
    );
  }

  if (buttons.length === 0) return null;
  return (
    <div className="grid gap-4">
      {open === null ? <div className="flex flex-wrap gap-2">{buttons}</div> : null}

      {open === "received" ? (
        <Panel title="Did it arrive?" onClose={() => setOpen(null)}>
          <p className="text-muted-foreground">
            Confirm only if the item is in your hands. You then have 24 hours to check it and report a problem before {o.storeName} is paid.
          </p>
          <Button onClick={() => run(() => api.POST("/api/v1/orders/{id}/received", path))} disabled={busy}>
            {busy ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <PackageCheck data-icon="inline-start" />}
            Yes, I have it
          </Button>
        </Panel>
      ) : null}

      {open === "confirm" ? (
        <Panel title="Accept and pay the seller?" onClose={() => setOpen(null)}>
          <p className="text-muted-foreground">
            Accept only if the item is as described. {o.storeName} gets {naira(o.priceKobo)} and this can&apos;t be undone.
          </p>
          <Button onClick={() => run(() => api.POST("/api/v1/orders/{id}/confirm", path))} disabled={busy}>
            {busy ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <PackageCheck data-icon="inline-start" />}
            Yes, all good. Pay the seller
          </Button>
        </Panel>
      ) : null}

      {open === "cancel" ? (
        <Panel title="Cancel this order?" onClose={() => setOpen(null)}>
          <form
            className="grid gap-3"
            onSubmit={(e) => {
              e.preventDefault();
              const reason = formValues(e.currentTarget).reason;
              void run(() =>
                side === "buyer"
                  ? api.POST("/api/v1/orders/{id}/cancel", { ...path, body: { reason: reason || undefined } })
                  : api.POST("/api/v1/vendor/orders/{id}/cancel", { ...path, body: { reason } }),
              );
            }}
          >
            <p className="text-muted-foreground">
              {side === "buyer"
                ? o.paidAt
                  ? `You'll get ${naira(o.priceKobo)} back, the price of what you bought. The protection fee isn't refunded.`
                  : o.sharedCheckout
                    ? `Nothing has been paid, so nothing is charged. This cancels all ${o.sharedCheckout.orders} orders in this checkout.`
                    : "Nothing has been paid, so nothing is charged."
                : "The buyer gets the price back, and you aren't paid. Cancelling often hurts your standing."}
            </p>
            <Field id="reason" label={side === "buyer" ? "Why? (optional)" : "Tell the buyer why"} required={side === "seller"} maxLength={300} />
            <SubmitButton busy={busy} variant="destructive" icon={Ban}>
              Cancel order
            </SubmitButton>
          </form>
        </Panel>
      ) : null}

      {open === "ship" ? (
        <Panel title="Mark as shipped" onClose={() => setOpen(null)}>
          <ShipForm
            order={o}
            onDone={(next) => {
              setOpen(null);
              onChange(next);
            }}
          />
        </Panel>
      ) : null}

      {open === "dispute" ? <DisputeForm order={o} onClose={() => setOpen(null)} onDone={onChange} /> : null}

      <ErrorAlert message={error} />
    </div>
  );
}

function Panel({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  return (
    <div className="grid animate-rise gap-3 rounded-2xl border-2 border-primary/20 p-4">
      <div className="flex items-center justify-between gap-3">
        <h3 className="font-sans text-lg font-bold">{title}</h3>
        <Button variant="ghost" size="icon-sm" aria-label="Close" onClick={onClose}>
          <X />
        </Button>
      </div>
      {children}
    </div>
  );
}

function DisputeForm({ order: o, onClose, onDone }: { order: Order; onClose: () => void; onDone: (o: Order) => void }) {
  const [keys, setKeys] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = formValues(e.currentTarget);
    setBusy(true);
    setError(null);
    const { error } = await api.POST("/api/v1/disputes", {
      body: { orderId: o.id, reason: v.reason as Schemas["OpenDisputeRequest"]["reason"], note: v.note, photoKeys: keys },
    });
    if (error) {
      setBusy(false);
      return setError(describe(error));
    }
    const { data } = await api.GET("/api/v1/orders/{id}", { params: { path: { id: o.id } } });
    setBusy(false);
    if (data) onDone(data);
    onClose();
  }

  return (
    <Panel title="Report a problem" onClose={onClose}>
      <form onSubmit={submit} className="grid gap-4">
        <p className="text-muted-foreground">The payment stays held while Kova looks into it. The seller has 48 hours to respond, then Kova decides.</p>
        <div className="grid gap-2">
          <Label htmlFor="reason" className="text-sm font-semibold">
            What went wrong?
          </Label>
          <Select id="reason" name="reason" required>
            {Object.entries(disputeReason)
              .filter(([k]) => !(o.status === "DELIVERED" && k === "NOT_RECEIVED"))
              .map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </Select>
        </div>
        <div className="grid gap-2">
          <Label htmlFor="note" className="text-sm font-semibold">
            Tell us what happened
          </Label>
          <Textarea id="note" name="note" required maxLength={2000} placeholder="What you expected, what you got." />
        </div>
        <EvidenceUploader orderId={o.id} onChange={setKeys} onError={setError} />
        <ErrorAlert message={error} />
        <SubmitButton busy={busy} icon={Flag}>
          Send report
        </SubmitButton>
      </form>
    </Panel>
  );
}

export function DisputeSummary({ order: o, side }: { order: Order; side: Side }) {
  const dispute = useQuery({
    queryKey: ["dispute", "order", o.id],
    queryFn: async () => {
      const { data, response } = await api.GET("/api/v1/orders/{orderId}/dispute", { params: { path: { orderId: o.id } } });
      return response.ok ? data! : null;
    },
  });
  const d = dispute.data;
  if (!d) return null;
  return (
    <Card className="grid gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-bold">Dispute {d.ref}</h2>
        <Pill tone={d.status === "RESOLVED" ? "forest" : "sun"}>
          {d.status === "AWAITING_SELLER" ? "Waiting for seller" : d.status === "AWAITING_ADMIN" ? "Kova is reviewing" : "Resolved"}
        </Pill>
      </div>
      <Facts
        rows={[
          ["Reason", disputeReason[d.reason]],
          ["Opened", when(d.createdAt)],
          ...(d.status === "AWAITING_SELLER" ? [["Seller responds by", when(d.respondBy)] as [string, string]] : []),
          ...(d.resolution ? [["Outcome", d.resolution === "REFUNDED_TO_BUYER" ? "Refunded to the buyer" : "Paid to the seller"] as [string, string]] : []),
        ]}
      />
      <Quote who={side === "buyer" ? "You" : "Buyer"} text={d.buyerNote} />
      {d.sellerNote ? <Quote who={side === "seller" ? "You" : "Seller"} text={d.sellerNote} /> : null}
      {d.resolutionNote ? <Quote who="Kova" text={d.resolutionNote} /> : null}
      {d.photos.length ? (
        <div className="flex flex-wrap gap-2">
          {d.photos.map((p) => (
            <a key={p.id} href={p.url} target="_blank" rel="noreferrer">
              <Photo src={p.url} alt={`${p.side.toLowerCase()} photo`} className="size-20 rounded-xl" />
            </a>
          ))}
        </div>
      ) : null}
    </Card>
  );
}

function Quote({ who, text }: { who: string; text: string }) {
  return (
    <div className="rounded-2xl bg-muted px-4 py-3">
      <span className="text-xs font-bold text-muted-foreground uppercase">{who}</span>
      <p className="whitespace-pre-line">{text}</p>
    </div>
  );
}
