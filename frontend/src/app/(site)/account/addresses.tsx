"use client";

import { useQueryClient } from "@tanstack/react-query";
import { MapPin, PencilLine, Plus, Save, Star, Trash2 } from "lucide-react";
import { useState } from "react";
import { ErrorAlert, SubmitButton, formValues } from "@/components/form";
import { AddressFields, addressOf } from "@/components/market/address-fields";
import { Pill } from "@/components/market/bits";
import { Button } from "@/components/ui/button";
import { addressesKey, useAddresses } from "@/lib/api/cart";
import { api, describe } from "@/lib/api/client";
import type { Schemas } from "@/lib/format";

type Address = Schemas["SavedAddress"];

/** Saved delivery addresses: add, edit, delete, choose the one checkout starts with. */
export function Addresses() {
  const queryClient = useQueryClient();
  const saved = useAddresses();
  const [editing, setEditing] = useState<string | null>(null); // an address id, or "new"
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const list = saved.data ?? [];

  async function run(call: Promise<{ data?: Address[]; error?: unknown }>) {
    setBusy(true);
    setError(null);
    const { data, error } = await call;
    setBusy(false);
    if (!data) return setError(describe(error));
    queryClient.setQueryData(addressesKey, data);
    setEditing(null);
  }

  const form = (a?: Address) => (
    <form
      className="grid animate-rise gap-4 rounded-2xl border-2 border-primary/20 p-4"
      onSubmit={(e) => {
        e.preventDefault();
        const body = { ...addressOf(formValues(e.currentTarget)), makeDefault: false };
        void run(a ? api.PUT("/api/v1/me/addresses/{id}", { params: { path: { id: a.id } }, body }) : api.POST("/api/v1/me/addresses", { body }));
      }}
    >
      <AddressFields initial={a} />
      <ErrorAlert message={error} />
      <div className="flex gap-2">
        <SubmitButton busy={busy} icon={Save} className="w-auto">
          Save address
        </SubmitButton>
        <Button type="button" variant="ghost" onClick={() => setEditing(null)}>
          Back
        </Button>
      </div>
    </form>
  );

  return (
    <section className="grid gap-4 rounded-3xl bg-card p-6 ring-1 ring-black/5">
      <div className="flex items-center justify-between gap-3">
        <h2 className="flex items-center gap-2 text-lg font-bold">
          <MapPin className="size-5 text-leaf" aria-hidden /> Delivery addresses
        </h2>
        {editing === null && list.length < 10 ? (
          <Button variant="outline" size="sm" onClick={() => { setError(null); setEditing("new"); }}>
            <Plus data-icon="inline-start" /> Add
          </Button>
        ) : null}
      </div>
      {editing === "new" ? form() : null}
      {!list.length && editing === null && !saved.isLoading ? (
        <p className="text-muted-foreground">Save an address and checkout takes a few seconds.</p>
      ) : null}
      <ul className="grid gap-3">
        {list.map((a) =>
          editing === a.id ? (
            <li key={a.id}>{form(a)}</li>
          ) : (
            <li key={a.id} className="grid gap-2 rounded-2xl bg-muted/60 p-4">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-semibold">{a.name}</span>
                <span className="text-sm text-muted-foreground">{a.phone}</span>
                {a.isDefault ? <Pill tone="mint">Default</Pill> : null}
              </div>
              <p className="text-sm">
                {a.address}, {a.city}, {a.state}
              </p>
              <div className="-ml-2 flex flex-wrap gap-1">
                <Button variant="ghost" size="sm" disabled={busy} onClick={() => { setError(null); setEditing(a.id); }}>
                  <PencilLine data-icon="inline-start" /> Edit
                </Button>
                {a.isDefault ? null : (
                  <Button variant="ghost" size="sm" disabled={busy} onClick={() => run(api.POST("/api/v1/me/addresses/{id}/default", { params: { path: { id: a.id } } }))}>
                    <Star data-icon="inline-start" /> Make default
                  </Button>
                )}
                <Button variant="ghost" size="sm" disabled={busy} onClick={() => run(api.DELETE("/api/v1/me/addresses/{id}", { params: { path: { id: a.id } } }))}>
                  <Trash2 data-icon="inline-start" /> Delete
                </Button>
              </div>
            </li>
          ),
        )}
      </ul>
      {editing === null ? <ErrorAlert message={error} /> : null}
    </section>
  );
}
