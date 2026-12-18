"use client";

import { useQueryClient } from "@tanstack/react-query";
import { CircleCheck, Loader2, Play, Scale, TriangleAlert } from "lucide-react";
import { useState } from "react";
import { ErrorAlert } from "@/components/form";
import { Card, Empty, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { useReconciliation } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { day, naira, when } from "@/lib/format";
import { AdminOnly } from "@/components/gates";

function AdminReconciliationContent() {
  const runs = useReconciliation();
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function runNow() {
    setBusy(true);
    setError(null);
    const { error } = await api.POST("/api/v1/admin/reconciliation/run", { params: { query: {} } });
    setBusy(false);
    if (error) return setError(describe(error));
    void queryClient.invalidateQueries({ queryKey: ["admin", "reconciliation"] });
  }

  if (runs.isLoading) return <PageLoading />;
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle
        title="Reconciliation"
        actions={
          <Button onClick={runNow} disabled={busy}>
            {busy ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <Play data-icon="inline-start" />}
            Check today so far
          </Button>
        }
      >
        Every night at 02:00 Kova checks that the ledger balances, matches the orders holding money, and matches what Paystack collected.
      </PageTitle>
      <ErrorAlert message={error} />
      {runs.data?.length ? (
        runs.data.map((r) => (
          <Card key={r.id} className="grid gap-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="flex items-center gap-2 text-lg font-bold">
                {r.status === "OK" ? <CircleCheck className="size-5 text-leaf" aria-hidden /> : <TriangleAlert className="size-5 text-destructive" aria-hidden />}
                {day(r.day)}
              </h2>
              <Pill tone={r.status === "OK" ? "mint" : "danger"}>{r.status}</Pill>
            </div>
            <div className="grid gap-2 text-sm sm:grid-cols-4">
              <Figure label="Paystack collected" value={r.collectedKobo == null ? "n/a" : naira(r.collectedKobo)} />
              <Figure label="Ledger booked" value={naira(r.chargedKobo)} />
              <Figure label="Held in escrow (ledger)" value={naira(r.pendingKobo)} />
              <Figure label="Held by orders" value={naira(r.escrowKobo)} />
            </div>
            {r.problems.length ? (
              <ul className="grid gap-1 rounded-2xl bg-destructive/8 p-3 text-sm text-destructive">
                {r.problems.map((p) => (
                  <li key={p}>{p}</li>
                ))}
              </ul>
            ) : null}
            <p className="text-xs text-muted-foreground">Checked {when(r.ranAt)}</p>
          </Card>
        ))
      ) : (
        <Empty icon={Scale} title="No checks yet">
          The first one runs tonight, or start one now.
        </Empty>
      )}
    </div>
  );
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="grid rounded-2xl bg-muted px-3 py-2">
      <span className="text-muted-foreground">{label}</span>
      <span className="font-display font-bold">{value}</span>
    </div>
  );
}

export default function AdminReconciliation() {
  return (
    <AdminOnly>
      <AdminReconciliationContent />
    </AdminOnly>
  );
}
