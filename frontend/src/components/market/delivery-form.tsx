"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Lock, MapPin, MessageSquareText, Plus } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert, SubmitButton, formValues } from "@/components/form";
import { AddressFields, addressOf } from "@/components/market/address-fields";
import { Card } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { addressesKey, useAddresses } from "@/lib/api/cart";
import { api } from "@/lib/api/client";
import { naira, type Schemas } from "@/lib/format";

type Delivery = Schemas["AddressRequest"];

/**
 * "Where should it go?" for both checkouts (buy now and cart): pick a saved address or type a new one,
 * then pay. {@code onPay} places the order and leaves the page; it returns a message if it couldn't.
 */
export function DeliveryForm({ totalKobo, disabled, onPay }: { totalKobo?: number; disabled?: boolean; onPay: (d: Delivery) => Promise<string | null> }) {
  const queryClient = useQueryClient();
  const saved = useAddresses();
  const [picked, setPicked] = useState<string | null>(null); // null: the default, "new": the form
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (saved.isLoading) return <PageLoading />;
  const list = saved.data ?? [];
  const chosen = picked === "new" ? undefined : (list.find((a) => a.id === picked) ?? list[0]);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = formValues(e.currentTarget);
    const address = chosen ? { name: chosen.name, phone: chosen.phone, address: chosen.address, city: chosen.city, state: chosen.state } : addressOf(v);
    setBusy(true);
    setError(null);
    if (!chosen && v.save === "on") {
      // Saving is a convenience: if it fails (say, 10 saved already), the order still goes ahead.
      const { data } = await api.POST("/api/v1/me/addresses", { body: { ...address, makeDefault: false } });
      if (data) queryClient.setQueryData(addressesKey, data);
    }
    const problem = await onPay({ ...address, note: v.note || undefined });
    if (problem) {
      setBusy(false);
      setError(problem);
    }
  }

  return (
    <form onSubmit={submit} className="grid content-start gap-6">
      <div className="grid gap-1.5">
        <h1 className="text-[28px] font-bold sm:text-[34px]">Where should it go?</h1>
        <p className="text-muted-foreground">Sellers see this address only after you pay.</p>
      </div>
      {list.length ? (
        <fieldset className="grid gap-2">
          <legend className="sr-only">Delivery address</legend>
          {list.map((a) => (
            <AddressChoice key={a.id} checked={chosen?.id === a.id} onPick={() => setPicked(a.id)}>
              <MapPin className="mt-0.5 size-5 shrink-0 text-leaf" aria-hidden />
              <span className="grid min-w-0">
                <span className="font-semibold">
                  {a.name} <span className="font-normal text-muted-foreground">· {a.phone}</span>
                </span>
                <span className="text-sm text-muted-foreground">
                  {a.address}, {a.city}, {a.state}
                </span>
              </span>
            </AddressChoice>
          ))}
          <AddressChoice checked={!chosen} onPick={() => setPicked("new")}>
            <Plus className="size-5 shrink-0 text-leaf" aria-hidden />
            <span className="font-semibold">Somewhere else</span>
          </AddressChoice>
        </fieldset>
      ) : null}
      <Card className="grid gap-4">
        {chosen ? null : (
          <>
            <AddressFields />
            <label className="flex items-center gap-3 text-sm font-semibold">
              <input type="checkbox" name="save" defaultChecked className="size-5 accent-primary" />
              Save this address for next time
            </label>
          </>
        )}
        <div className="grid gap-2">
          <Label htmlFor="note" className="text-sm font-semibold">
            <MessageSquareText className="size-4" aria-hidden /> Delivery note (optional)
          </Label>
          <Textarea id="note" name="note" maxLength={200} placeholder="Landmark, best time to call…" className="min-h-20" />
        </div>
      </Card>
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={Lock} size="lg" disabled={busy || disabled || !totalKobo}>
        {totalKobo ? `Pay ${naira(totalKobo)} securely` : "Pay securely"}
      </SubmitButton>
      <p className="-mt-3 text-center text-xs text-muted-foreground">You&apos;ll pay on Paystack by bank transfer, card or USSD, then come straight back.</p>
    </form>
  );
}

function AddressChoice({ checked, onPick, children }: { checked: boolean; onPick: () => void; children: React.ReactNode }) {
  return (
    <label
      className={cn(
        "flex cursor-pointer items-start gap-3 rounded-3xl bg-card p-4 ring-1 ring-black/5 transition-colors has-focus-visible:ring-2 has-focus-visible:ring-primary",
        checked ? "bg-mint/50 ring-2 ring-primary" : "hover:bg-mint/30",
      )}
    >
      <input type="radio" name="addressId" checked={checked} onChange={onPick} className="sr-only" />
      {children}
    </label>
  );
}
