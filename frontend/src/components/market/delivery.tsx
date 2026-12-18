"use client";

import { Bike, Check, Copy, KeyRound, Link2, Loader2, LockKeyhole, MessageCircle, Package, RefreshCw, Send, ShieldCheck, Truck } from "lucide-react";
import { useEffect, useState } from "react";
import { cn } from "cn";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Card } from "@/components/market/bits";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { api, describe } from "@/lib/api/client";
import { when, type Schemas } from "@/lib/format";

type Order = Schemas["OrderView"];
type Method = NonNullable<Schemas["ShipRequest"]["method"]>;

const lagosToday = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Lagos" }).format(new Date()); // yyyy-mm-dd
const addDays = (iso: string, n: number) => {
  const d = new Date(`${iso}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
};

/** "with the seller's rider", "by GIG Logistics · GIG-123". */
export function shippedHow(s: Order["shipping"]) {
  if (!s.method) return null;
  const how = s.method === "OWN_RIDER" ? "Seller's rider" : s.method === "COURIER" ? `${s.carrier}` : `Waybill${s.carrier ? ` via ${s.carrier}` : ""}`;
  return s.trackingNumber ? `${how} · ${s.trackingNumber}` : how;
}

/** Buyer: the code to give the rider, until it's delivered. */
export function DeliveryCodeCard({ order: o }: { order: Order }) {
  const code = o.shipping.code;
  if (!code) return null;
  return (
    <Card className="grid gap-3 bg-forest text-white ring-0">
      <div className="flex items-center gap-2">
        <KeyRound className="size-5 text-sun" aria-hidden />
        <h2 className="text-lg font-bold">Your delivery code</h2>
      </div>
      <p className="font-display text-4xl font-bold tracking-[0.3em] tabular-nums" aria-label={`Delivery code ${code.split("").join(" ")}`}>
        {code}
      </p>
      <p className="flex gap-2 text-sm text-white/80">
        <ShieldCheck className="mt-0.5 size-4 shrink-0 text-sun" aria-hidden />
        Give it to the rider only once the item is in your hands. It tells Kova you received it. Kova will never ask you for it.
      </p>
      {o.shipping.codeLocked ? (
        <p className="rounded-xl bg-white/10 px-3 py-2 text-sm">
          Wrong codes were entered too many times, so code entry is locked. If you have the item, tap &ldquo;I&apos;ve received it&rdquo;.
        </p>
      ) : null}
    </Card>
  );
}

/** Seller: how it travels and when it should arrive. */
export function ShipForm({ order: o, onDone }: { order: Order; onDone: (o: Order) => void }) {
  const [method, setMethod] = useState<Method>("OWN_RIDER");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const today = lagosToday();
  const methods: { value: Method; label: string; icon: typeof Bike; hint: string }[] = [
    { value: "OWN_RIDER", label: "My rider", icon: Bike, hint: "You or your rider deliver. Send them the rider link." },
    { value: "COURIER", label: "Courier", icon: Truck, hint: "GIG, Sendbox, Kwik… The buyer confirms when it arrives." },
    { value: "WAYBILL", label: "Waybill", icon: Package, hint: "Park or transport company. The buyer confirms on pick-up." },
  ];

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = formValues(e.currentTarget);
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/vendor/orders/{id}/ship", {
      params: { path: { id: o.id } },
      body: { method, carrier: v.carrier || undefined, trackingNumber: v.trackingNumber || undefined, expectedBy: v.expectedBy, trackingNote: v.trackingNote || undefined },
    });
    setBusy(false);
    if (error || !data) return setError(describe(error));
    onDone(data);
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <fieldset className="grid gap-2">
        <legend className="mb-2 text-sm font-semibold">How is it travelling?</legend>
        <div className="grid gap-2 sm:grid-cols-3">
          {methods.map((m) => (
            <button
              key={m.value}
              type="button"
              aria-pressed={method === m.value}
              onClick={() => setMethod(m.value)}
              className={cn("grid gap-1 rounded-2xl p-3 text-left ring-1 transition-colors", method === m.value ? "bg-mint ring-forest/40" : "ring-black/10 hover:bg-muted")}
            >
              <span className="flex items-center gap-2 font-semibold">
                <m.icon className="size-4" aria-hidden /> {m.label}
              </span>
              <span className="text-xs text-muted-foreground">{m.hint}</span>
            </button>
          ))}
        </div>
      </fieldset>
      {method !== "OWN_RIDER" ? (
        <div className="grid gap-4 sm:grid-cols-2">
          <Field id="carrier" label={method === "COURIER" ? "Courier" : "Transport company (optional)"} required={method === "COURIER"} maxLength={60} placeholder={method === "COURIER" ? "GIG Logistics" : "ABC Transport"} icon={Truck} />
          <Field id="trackingNumber" label={method === "WAYBILL" ? "Waybill number" : "Tracking number (optional)"} required={method === "WAYBILL"} maxLength={60} />
        </div>
      ) : null}
      <div className="grid gap-2">
        <Label htmlFor="expectedBy" className="text-sm font-semibold">
          Expected delivery date
        </Label>
        <input id="expectedBy" name="expectedBy" type="date" required min={today} max={addDays(today, 7)} defaultValue={addDays(today, 2)}
          className="h-12 rounded-xl border border-input bg-card px-4 outline-none focus-visible:border-primary focus-visible:ring-4 focus-visible:ring-primary/15" />
      </div>
      <Field id="trackingNote" label="Note for the buyer (optional)" maxLength={200} placeholder="Rider will call before arriving" />
      <p className="text-sm text-muted-foreground">
        On delivery the buyer gives their 6-digit code. Once it&apos;s entered, the buyer has 24 hours to check the item, then you&apos;re paid.
        If delivery is never confirmed, you&apos;re paid 3 days after the expected date unless the buyer reports a problem.
      </p>
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={Send}>
        It&apos;s on its way
      </SubmitButton>
    </form>
  );
}

/** Seller, while on its way: the rider link (shown once after shipping) and code entry for in-person hand-overs. */
export function SellerDelivery({ order: o, onChange }: { order: Order; onChange: (o: Order) => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const path = { params: { path: { id: o.id } } };
  const link = o.shipping.riderLinkPath && typeof window !== "undefined" ? `${window.location.origin}${o.shipping.riderLinkPath}` : null;

  async function newLink() {
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/vendor/orders/{id}/rider-link", path);
    setBusy(false);
    if (error || !data) return setError(describe(error));
    onChange(data);
  }

  async function enterCode(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/vendor/orders/{id}/delivery-code", { ...path, body: { code: formValues(e.currentTarget).code } });
    setBusy(false);
    if (error || !data) return setError(describe(error));
    onChange(data);
  }

  return (
    <Card className="grid gap-4">
      <h2 className="text-lg font-bold">Delivery</h2>
      {o.shipping.method === "OWN_RIDER" || link ? (
        <div className="grid gap-2">
          <h3 className="flex items-center gap-2 font-semibold">
            <Link2 className="size-4" aria-hidden /> Rider link
          </h3>
          {link ? (
            <>
              <p className="text-sm text-muted-foreground">Send this to your rider. On hand-over they enter the buyer&apos;s code on it. It&apos;s shown only now, so send it before you leave this page.</p>
              <code className="rounded-xl bg-muted px-3 py-2 text-sm break-all">{link}</code>
              <div className="flex flex-wrap gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    void navigator.clipboard.writeText(link).then(() => setCopied(true));
                  }}
                >
                  {copied ? <Check data-icon="inline-start" /> : <Copy data-icon="inline-start" />} {copied ? "Copied" : "Copy link"}
                </Button>
                <a
                  className="inline-flex h-10 items-center gap-1.5 rounded-full bg-[#25D366] px-4 text-sm font-semibold text-white"
                  href={`https://wa.me/?text=${encodeURIComponent(`Kova delivery ${o.ref}: when you hand over the item, enter the buyer's code here: ${link}`)}`}
                  target="_blank"
                  rel="noreferrer"
                >
                  <MessageCircle className="size-4" aria-hidden /> Send on WhatsApp
                </a>
              </div>
            </>
          ) : (
            <div className="flex flex-wrap items-center gap-3">
              <p className="text-sm text-muted-foreground">Lost the link, or sent it to the wrong person? A new one stops the old one working.</p>
              <Button variant="outline" size="sm" onClick={newLink} disabled={busy}>
                <RefreshCw data-icon="inline-start" /> New rider link
              </Button>
            </div>
          )}
        </div>
      ) : (
        <p className="text-sm text-muted-foreground">The buyer confirms when they collect it. If they don&apos;t, you&apos;re paid 3 days after the expected date unless they report a problem.</p>
      )}

      {o.shipping.codeLocked ? (
        <p className="flex gap-2 rounded-xl bg-destructive/10 px-3 py-2 text-sm text-destructive">
          <LockKeyhole className="mt-0.5 size-4 shrink-0" aria-hidden />
          Too many wrong codes: code entry is locked. The buyer can still confirm delivery, or Kova support can unlock it.
        </p>
      ) : (
        <form onSubmit={enterCode} className="grid gap-2">
          <h3 className="flex items-center gap-2 font-semibold">
            <KeyRound className="size-4" aria-hidden /> Handing it over yourself?
          </h3>
          <div className="flex flex-wrap items-end gap-2">
            <div className="min-w-40 flex-1">
              <Field id="code" label="Buyer's 6-digit code" inputMode="numeric" pattern="\s*\d{6}\s*" maxLength={8} required autoComplete="off" />
            </div>
            <SubmitButton busy={busy} icon={Check}>
              Mark delivered
            </SubmitButton>
          </div>
          {o.shipping.codeAttempts > 0 ? <p className="text-sm text-muted-foreground">{5 - o.shipping.codeAttempts} tries left.</p> : null}
        </form>
      )}
      <ErrorAlert message={error} />
    </Card>
  );
}

/** The rider's page (no sign-in): order basics and the code box. */
export function RiderDelivery({ token }: { token: string }) {
  const [view, setView] = useState<Schemas["RiderView"] | null | undefined>(undefined);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void api.GET("/api/v1/deliveries/{token}", { params: { path: { token } } }).then(({ data }) => setView(data ?? null));
  }, [token]);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/deliveries/{token}/confirm", { params: { path: { token } }, body: { code: formValues(e.currentTarget).code } });
    setBusy(false);
    if (error || !data) return setError(describe(error));
    setView(data);
  }

  if (view === undefined) {
    return <Loader2 className="mx-auto size-6 animate-spin text-muted-foreground" aria-label="Loading" />;
  }
  if (view === null) {
    return (
      <Card className="grid gap-2 text-center">
        <h1 className="text-xl font-bold">This link isn&apos;t active</h1>
        <p className="text-muted-foreground">The order may already be delivered, or the seller sent a newer link.</p>
      </Card>
    );
  }
  const delivered = view.status === "DELIVERED" || view.status === "COMPLETED";
  return (
    <Card className="grid gap-5">
      <div className="grid gap-1">
        <span className="text-sm text-muted-foreground">
          Kova delivery · {view.ref} · {view.storeName}
        </span>
        <h1 className="text-xl font-bold">
          {view.quantity > 1 ? `${view.quantity} × ` : ""}
          {view.title}
        </h1>
        <p>
          For <span className="font-semibold">{view.buyerFirstName}</span> in {view.city}, {view.state}
        </p>
      </div>
      {delivered ? (
        <div className="flex items-center gap-3 rounded-2xl bg-mint p-4 text-forest">
          <Check className="size-6 shrink-0" aria-hidden />
          <p className="font-semibold">Delivered. Thank you!</p>
        </div>
      ) : view.codeLocked ? (
        <p className="flex gap-2 rounded-2xl bg-destructive/10 p-4 text-destructive">
          <LockKeyhole className="mt-0.5 size-5 shrink-0" aria-hidden />
          Too many wrong codes. Ask the buyer to tap &ldquo;I&apos;ve received it&rdquo; in Kova, or call the seller.
        </p>
      ) : (
        <form onSubmit={submit} className="grid gap-3">
          <p className="text-muted-foreground">Hand over the item, then ask the buyer for their 6-digit Kova delivery code and enter it here.</p>
          <Field id="code" label="Buyer's code" inputMode="numeric" pattern="\s*\d{6}\s*" maxLength={8} required autoComplete="one-time-code" autoFocus className="text-center text-2xl tracking-[0.3em]" />
          <ErrorAlert message={error} />
          <SubmitButton busy={busy} icon={Check}>
            Confirm delivery
          </SubmitButton>
        </form>
      )}
    </Card>
  );
}

/** Buyer, delivered: the check window. */
export function CheckWindow({ order: o }: { order: Order }) {
  return (
    <div className="flex items-start gap-3 rounded-3xl bg-sun/50 p-5">
      <ShieldCheck className="mt-0.5 size-6 shrink-0 text-forest" aria-hidden />
      <p>
        <span className="font-bold">Delivered. Check your item.</span> Happy with it? Accept it and the seller gets paid. Something wrong? Report it before{" "}
        <span className="font-semibold">{when(o.autoReleaseAt)}</span>. After that, the payment goes to the seller.
      </p>
    </div>
  );
}
