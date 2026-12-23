"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Check, Landmark, X } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { AdminOnly } from "@/components/gates";
import { Card, Empty, Facts, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { usePayoutChanges } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { when, type Schemas } from "@/lib/format";

function PayoutChangesContent() {
  const [decided, setDecided] = useState(false);
  const list = usePayoutChanges(decided);
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Payout accounts">
        Sellers asking to be paid somewhere else. If anything looks off, contact them another way before you approve.
      </PageTitle>
      <div className="flex gap-1">
        {["To review", "Decided"].map((label, i) => (
          <button
            key={label}
            type="button"
            onClick={() => setDecided(i === 1)}
            className={cn("rounded-full px-4 py-2 text-sm font-semibold", decided === (i === 1) ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
          >
            {label}
          </button>
        ))}
      </div>
      {list.isLoading ? (
        <PageLoading />
      ) : list.isError ? (
        <ErrorAlert message={describe(list.error)} />
      ) : list.data?.length ? (
        list.data.map((c) => <Row key={c.change.id} item={c} />)
      ) : (
        <Empty icon={Landmark} title="Nothing here">
          {decided ? "No change has been decided yet." : "No seller is waiting."}
        </Empty>
      )}
    </div>
  );
}

function Row({ item }: { item: Schemas["AdminPayoutChangeView"] }) {
  const queryClient = useQueryClient();
  const [declining, setDeclining] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const c = item.change;
  const path = { params: { path: { id: c.id } } };

  async function done(call: Promise<{ error?: unknown }>) {
    setBusy(true);
    setError(null);
    const { error } = await call;
    setBusy(false);
    if (error) return setError(describe(error));
    void queryClient.invalidateQueries({ queryKey: ["admin", "payout-changes"] });
  }

  return (
    <Card className="grid gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="grid">
          <span className="text-lg font-bold">{item.storeName}</span>
          <span className="text-sm text-muted-foreground">
            {item.email} · asked {when(c.requestedAt)}
          </span>
        </div>
        <Pill tone={c.status === "PENDING" ? "sun" : c.status === "APPROVED" ? "mint" : c.status === "REJECTED" ? "danger" : "muted"}>{c.status.toLowerCase()}</Pill>
      </div>
      <Facts
        rows={[
          ["Verified name", item.legalName],
          ["New account", `${c.bankName} ${c.accountNumber}`],
          ["Name on it", c.accountName ?? "—"],
          ["Replaces", `${item.oldBankName} ${item.oldAccount}`],
          ["Asked from", item.requestedIp ?? "—"],
          ...(c.rejectReason ? [["Reason", c.rejectReason] as [string, string]] : []),
        ]}
      />
      {c.status !== "PENDING" ? null : declining ? (
        <form
          className="grid gap-3"
          onSubmit={(e) => {
            e.preventDefault();
            void done(api.POST("/api/v1/admin/payout-changes/{id}/reject", { ...path, body: { reason: formValues(e.currentTarget).reason } }));
          }}
        >
          <Field id={`reason-${c.id}`} name="reason" label="Reason (the seller sees it)" required maxLength={300} />
          <div className="flex gap-2">
            <SubmitButton busy={busy} variant="destructive" icon={X} className="w-auto">
              Decline
            </SubmitButton>
            <Button type="button" variant="ghost" onClick={() => setDeclining(false)}>
              Back
            </Button>
          </div>
        </form>
      ) : (
        <div className="flex flex-wrap gap-2">
          <Button disabled={busy} onClick={() => done(api.POST("/api/v1/admin/payout-changes/{id}/approve", path))}>
            <Check data-icon="inline-start" /> Approve
          </Button>
          <Button variant="outline" disabled={busy} onClick={() => setDeclining(true)}>
            <X data-icon="inline-start" /> Decline
          </Button>
        </div>
      )}
      <ErrorAlert message={error} />
    </Card>
  );
}

export default function AdminPayoutChanges() {
  return (
    <AdminOnly>
      <PayoutChangesContent />
    </AdminOnly>
  );
}
