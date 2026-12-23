"use client";

import { ArrowRight, Minus, Plus, ShoppingCart, Trash2 } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { ErrorAlert } from "@/components/form";
import { Card, Empty, Facts, PageTitle } from "@/components/market/bits";
import { EscrowNote } from "@/components/market/escrow-note";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { useCart, useSetCartItem } from "@/lib/api/cart";
import { describe } from "@/lib/api/client";
import { naira, type Schemas } from "@/lib/format";

export function Cart() {
  const cart = useCart();
  const setItem = useSetCartItem();
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  if (cart.isLoading) return <PageLoading />;
  const c = cart.data;
  if (!c?.sellers.length) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-16 sm:px-6">
        {cart.isError ? (
          <ErrorAlert message={describe(cart.error)} />
        ) : (
          <Empty icon={ShoppingCart} title="Your cart is empty">
            <p className="mb-4">Add things from different sellers and pay for them all at once.</p>
            <Link href="/search" className={buttonVariants()}>
              Browse listings
            </Link>
          </Empty>
        )}
      </div>
    );
  }

  async function change(listingId: string, quantity: number) {
    setBusy(listingId);
    const problem = await setItem(listingId, quantity);
    setBusy(null);
    setError(problem ? describe(problem) : null);
  }

  return (
    <div className="mx-auto grid max-w-6xl animate-rise gap-8 px-4 py-10 sm:px-6 lg:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
      <div className="grid content-start gap-5">
        <PageTitle title="Your cart">
          {c.sellers.length > 1 ? "One payment. Each seller ships their part as its own order." : "Nothing is reserved until you check out."}
        </PageTitle>
        <ErrorAlert message={error} />
        {c.sellers.map((s) => (
          <Card key={s.vendorId} className="grid gap-4">
            <div className="flex items-center justify-between gap-3">
              <Link href={`/stores/${s.vendorId}`} className="font-bold hover:underline">
                {s.storeName}
              </Link>
              <span className="text-sm text-muted-foreground">Protection fee {naira(s.serviceFeeKobo)}</span>
            </div>
            <ul className="grid gap-4">
              {s.items.map((i) => (
                <CartLine key={i.listingId} item={i} busy={busy === i.listingId} onChange={(q) => change(i.listingId, q)} />
              ))}
            </ul>
            <ErrorAlert message={s.problem ?? null} />
          </Card>
        ))}
      </div>
      <aside className="grid content-start gap-4 lg:sticky lg:top-24 lg:self-start">
        <Card className="grid gap-4">
          <h2 className="text-lg font-bold">Summary</h2>
          <Facts
            rows={[
              ["Items", naira(c.priceKobo)],
              [c.sellers.length > 1 ? `Kova protection fee (${c.sellers.length} sellers)` : "Kova protection fee", naira(c.serviceFeeKobo)],
              ["Total", <span key="t" className="font-display text-lg">{naira(c.totalKobo)}</span>],
            ]}
          />
          {c.ready ? (
            <Link href="/checkout" className={buttonVariants({ size: "lg", className: "w-full" })}>
              Check out <ArrowRight data-icon="inline-end" />
            </Link>
          ) : (
            <p className="rounded-2xl bg-sun/40 px-4 py-3 text-sm font-semibold">Sort out the items marked above to continue.</p>
          )}
        </Card>
        <EscrowNote who={c.sellers.length > 1 ? "Each seller" : c.sellers[0].storeName} />
      </aside>
    </div>
  );
}

function CartLine({ item: i, busy, onChange }: { item: Schemas["CartItemView"]; busy: boolean; onChange: (quantity: number) => void }) {
  const short = i.available < i.quantity;
  return (
    <li className="flex gap-4">
      <Link href={`/listings/${i.listingId}`} className="shrink-0">
        <Photo src={i.coverUrl} alt="" className="size-20 rounded-2xl" />
      </Link>
      <div className="grid min-w-0 flex-1 content-start gap-1.5">
        <div className="flex items-start justify-between gap-3">
          <Link href={`/listings/${i.listingId}`} className="line-clamp-2 font-semibold hover:underline">
            {i.title}
          </Link>
          <span className={short ? "font-display font-bold text-muted-foreground line-through" : "font-display font-bold"}>{naira(i.priceKobo)}</span>
        </div>
        {short ? (
          <p className="text-sm font-semibold text-destructive">
            {i.available === 0 ? "Sold out. Remove it to continue." : `Only ${i.available} left. Lower the quantity.`}
          </p>
        ) : i.quantity > 1 ? (
          <p className="text-sm text-muted-foreground">{naira(i.unitPriceKobo)} each</p>
        ) : null}
        <div className="flex items-center gap-2">
          <div className="flex items-center gap-1 rounded-full bg-muted p-1">
            <Button variant="ghost" size="icon-sm" aria-label={`One less: ${i.title}`} disabled={busy || i.quantity <= 1 || i.available === 0} onClick={() => onChange(short ? i.available : i.quantity - 1)}>
              <Minus />
            </Button>
            <span className="w-8 text-center font-bold tabular-nums">{i.quantity}</span>
            <Button variant="ghost" size="icon-sm" aria-label={`One more: ${i.title}`} disabled={busy || i.quantity >= Math.min(10, i.available)} onClick={() => onChange(i.quantity + 1)}>
              <Plus />
            </Button>
          </div>
          <Button variant="ghost" size="sm" disabled={busy} onClick={() => onChange(0)}>
            <Trash2 data-icon="inline-start" /> Remove
          </Button>
        </div>
      </div>
    </li>
  );
}
