"use client";

import { useQuery } from "@tanstack/react-query";
import { Building2, Home, Lock, MapPin, MessageSquareText, Phone, ShieldCheck, UserRound } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Card, Facts } from "@/components/market/bits";
import { Photo } from "@/components/market/photo";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { Label } from "@/components/ui/label";
import { Select, Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { NIGERIAN_STATES, naira, type Schemas } from "@/lib/format";

type Address = Schemas["AddressRequest"];
const SAVED = "kova.delivery-address";

export function Checkout({ listingId, quantity }: { listingId: string; quantity: number }) {
  return (
    <RequireAuth>
      <CheckoutForm listingId={listingId} quantity={quantity} />
    </RequireAuth>
  );
}

function CheckoutForm({ listingId, quantity }: { listingId: string; quantity: number }) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // The last address used on this device, to save typing. Kept in the browser only. This form renders
  // only in the browser (after sign-in), so localStorage is there on first render.
  const [saved] = useState<Partial<Address> | null>(() => {
    try {
      return JSON.parse(localStorage.getItem(SAVED) ?? "null");
    } catch {
      return null;
    }
  });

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

  async function pay(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const v = formValues(e.currentTarget);
    const delivery: Address = { name: v.name, phone: v.phone, address: v.address, city: v.city, state: v.state, note: v.note || undefined };
    const { data: order, error: failed } = await api.POST("/api/v1/orders", { body: { listingId, quantity, delivery } });
    if (!order) {
      setBusy(false);
      return setError(describe(failed));
    }
    localStorage.setItem(SAVED, JSON.stringify({ ...delivery, note: undefined }));
    const started = await api.POST("/api/v1/orders/{id}/checkout", { params: { path: { id: order.id } } });
    if (started.data?.checkoutUrl) {
      window.location.assign(started.data.checkoutUrl);
      return;
    }
    // The order exists; paying can be retried from its page.
    router.push(`/orders/${order.id}`);
  }

  if (listing.isLoading) return <PageLoading />;
  if (!listing.data) {
    return <p className="mx-auto max-w-2xl px-4 py-16 text-lg sm:px-6">This item isn&apos;t available any more.</p>;
  }
  const l = listing.data;

  return (
    <div className="mx-auto grid max-w-5xl animate-rise gap-8 px-4 py-10 sm:px-6 lg:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)]">
      <form onSubmit={pay} className="grid content-start gap-6">
        <div className="grid gap-1.5">
          <h1 className="text-[28px] font-bold sm:text-[34px]">Where should it go?</h1>
          <p className="text-muted-foreground">The seller sees this address only after you pay.</p>
        </div>
        <Card className="grid gap-4">
          <Field id="name" label="Full name" icon={UserRound} autoComplete="name" defaultValue={saved?.name} required maxLength={100} />
          <Field id="phone" label="Phone number" icon={Phone} type="tel" autoComplete="tel" placeholder="0801 234 5678" defaultValue={saved?.phone} required />
          <Field id="address" label="Street address" icon={Home} autoComplete="street-address" defaultValue={saved?.address} required maxLength={200} />
          <div className="grid gap-4 sm:grid-cols-2">
            <Field id="city" label="City or town" icon={Building2} autoComplete="address-level2" defaultValue={saved?.city} required maxLength={60} />
            <div className="grid gap-2">
              <Label htmlFor="state" className="text-sm font-semibold">
                State
              </Label>
              <Select id="state" name="state" defaultValue={saved?.state ?? "Lagos"} required>
                {NIGERIAN_STATES.map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </Select>
            </div>
          </div>
          <div className="grid gap-2">
            <Label htmlFor="note" className="text-sm font-semibold">
              <MessageSquareText className="size-4" aria-hidden /> Note for the seller (optional)
            </Label>
            <Textarea id="note" name="note" maxLength={300} placeholder="Landmark, best time to call…" className="min-h-20" />
          </div>
        </Card>
        <ErrorAlert message={error} />
        <SubmitButton busy={busy} icon={Lock} size="lg" disabled={busy || !quote.data}>
          {quote.data ? `Pay ${naira(quote.data.totalKobo)} securely` : "Pay securely"}
        </SubmitButton>
        <p className="-mt-3 text-center text-xs text-muted-foreground">You&apos;ll pay on Paystack by bank transfer, card or USSD, then come straight back.</p>
      </form>

      <aside className="grid content-start gap-4">
        <Card className="grid gap-4">
          <div className="flex gap-4">
            <Photo src={l.photos[0]?.url} alt={l.title} className="size-20 shrink-0 rounded-2xl" />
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
        <div className="flex gap-3 rounded-3xl bg-forest p-5 text-white">
          <ShieldCheck className="size-6 shrink-0 text-sun" aria-hidden />
          <p className="text-sm text-white/85">
            Kova holds your payment. {l.store.name} gets it only after you confirm delivery, or if you don&apos;t report a problem
            within 48 hours of shipping.
          </p>
        </div>
      </aside>
    </div>
  );
}
