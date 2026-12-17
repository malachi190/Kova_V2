"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Check, Banknote, X } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Card, Empty, Facts, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { useAdminWithdrawals } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { naira, when, type Schemas } from "@/lib/format";
import { AdminOnly } from "@/components/gates";

type Status = Schemas["WithdrawalView"]["status"];
const filters: { label: string; status?: Status }[] = [
  { label: "To approve", status: "AWAITING_APPROVAL" },
  { label: "Sending", status: "PROCESSING" },
  { label: "Failed", status: "FAILED" },
  { label: "All" },
];

function AdminWithdrawalsContent() {
  const [f, setF] = useState(0);
  const list = useAdminWithdrawals(filters[f].status);
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Withdrawals">Withdrawals over ₦500,000 wait here for a check before Kova sends them.</PageTitle>
      <div className="flex gap-1 overflow-x-auto">
        {filters.map((x, i) => (
          <button key={x.label} type="button" onClick={() => setF(i)} className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", i === f ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}>
            {x.label}
          </button>
        ))}
      </div>
      {list.isLoading ? (
        <PageLoading />
      ) : list.data?.length ? (
        list.data.map((w) => <Row key={w.withdrawal.id} item={w} />)
      ) : (
        <Empty icon={Banknote} title="Nothing here">
          All clear.
        </Empty>
      )}
    </div>
  );
}

function Row({ item }: { item: Schemas["AdminWithdrawalView"] }) {
  const queryClient = useQueryClient();
  const [rejecting, setRejecting] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const w = item.withdrawal;
  const path = { params: { path: { id: w.id } } };

  async function done<T>(call: Promise<{ data?: T; error?: unknown }>) {
    setBusy(true);
    setError(null);
    const { error } = await call;
    setBusy(false);
    if (error) return setError(describe(error));
    void queryClient.invalidateQueries({ queryKey: ["admin", "withdrawals"] });
  }

  return (
    <Card className="grid gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="grid">
          <span className="font-display text-xl font-bold">{naira(w.amountKobo)}</span>
          <span className="text-sm text-muted-foreground">
            {item.storeName} · {when(w.createdAt)}
          </span>
        </div>
        <Pill tone={w.status === "AWAITING_APPROVAL" ? "sun" : w.status === "SUCCEEDED" ? "mint" : w.status === "FAILED" || w.status === "REJECTED" ? "danger" : "muted"}>
          {w.status.replace("_", " ").toLowerCase()}
        </Pill>
      </div>
      <Facts rows={[["To", `${w.bankName} ${w.accountNumber}`], ["Account name", w.accountName], ...(w.failureReason ? [["Reason", w.failureReason] as [string, string]] : [])]} />
      {w.status === "AWAITING_APPROVAL" ? (
        rejecting ? (
          <form
            className="grid gap-3"
            onSubmit={(e) => {
              e.preventDefault();
              void done(api.POST("/api/v1/admin/withdrawals/{id}/reject", { ...path, body: { reason: formValues(e.currentTarget).reason } }));
            }}
          >
            <Field id={`reason-${w.id}`} name="reason" label="Reason (the seller sees it)" required maxLength={300} />
            <div className="flex gap-2">
              <SubmitButton busy={busy} variant="destructive" icon={X} className="w-auto">
                Decline
              </SubmitButton>
              <Button type="button" variant="ghost" onClick={() => setRejecting(false)}>
                Back
              </Button>
            </div>
          </form>
        ) : (
          <div className="flex flex-wrap gap-2">
            <Button disabled={busy} onClick={() => done(api.POST("/api/v1/admin/withdrawals/{id}/approve", path))}>
              <Check data-icon="inline-start" /> Approve and send
            </Button>
            <Button variant="outline" disabled={busy} onClick={() => setRejecting(true)}>
              <X data-icon="inline-start" /> Decline
            </Button>
          </div>
        )
      ) : null}
      <ErrorAlert message={error} />
    </Card>
  );
}

export default function AdminWithdrawals() {
  return (
    <AdminOnly>
      <AdminWithdrawalsContent />
    </AdminOnly>
  );
}
