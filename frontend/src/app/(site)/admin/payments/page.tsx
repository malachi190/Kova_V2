"use client";

import { useQueryClient } from "@tanstack/react-query";
import { CreditCard, RotateCcw, Undo2 } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Card, Empty, Facts, PageTitle, StatusPill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { useFailedRefunds, useHeldPayments } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { naira, when, type Schemas } from "@/lib/format";
import { AdminOnly } from "@/components/gates";

function AdminPaymentsContent() {
  const held = useHeldPayments();
  const failed = useFailedRefunds();
  if (held.isLoading || failed.isLoading) return <PageLoading />;
  return (
    <div className="grid animate-rise gap-8">
      <PageTitle title="Payments">Payments that didn&apos;t match their order, and refunds Paystack couldn&apos;t complete.</PageTitle>
      <section className="grid gap-3">
        <h2 className="text-xl font-bold">Held payments</h2>
        {held.data?.length ? held.data.map((o) => <Held key={o.id} order={o} />) : <Empty icon={CreditCard} title="No held payments" />}
      </section>
      <section className="grid gap-3">
        <h2 className="text-xl font-bold">Failed refunds</h2>
        {failed.data?.length ? failed.data.map((o) => <FailedRefund key={o.id} order={o} />) : <Empty icon={Undo2} title="No failed refunds" />}
      </section>
    </div>
  );
}

function Held({ order: o }: { order: Schemas["OrderView"] }) {
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <Card className="grid gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="font-semibold">
          {o.ref} · {o.title}
        </span>
        <StatusPill status={o.status} />
      </div>
      <Facts rows={[["Expected", naira(o.totalKobo)], ["Placed", when(o.createdAt)], ["Store", o.storeName]]} />
      {open ? (
        <form
          className="grid gap-3"
          onSubmit={async (e) => {
            e.preventDefault();
            setBusy(true);
            setError(null);
            const { error } = await api.POST("/api/v1/admin/orders/{id}/refund-held-payment", {
              params: { path: { id: o.id } },
              body: { reason: formValues(e.currentTarget).reason },
            });
            setBusy(false);
            if (error) return setError(describe(error));
            void queryClient.invalidateQueries({ queryKey: ["admin", "held-payments"] });
          }}
        >
          <Field id={`reason-${o.id}`} name="reason" label="Reason" required maxLength={300} defaultValue="Amount paid didn't match the order" />
          <SubmitButton busy={busy} icon={Undo2} className="sm:w-auto sm:justify-self-start">
            Refund what was paid
          </SubmitButton>
        </form>
      ) : (
        <Button variant="outline" className="justify-self-start" onClick={() => setOpen(true)}>
          <Undo2 data-icon="inline-start" /> Refund the buyer
        </Button>
      )}
      <ErrorAlert message={error} />
    </Card>
  );
}

function FailedRefund({ order: o }: { order: Schemas["OrderView"] }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <Card className="grid gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Link href={`/orders/${o.id}`} className="font-semibold hover:underline">
          {o.ref} · {o.title}
        </Link>
        <StatusPill status={o.status} />
      </div>
      <Facts rows={[["Refund", naira(o.refund?.amountKobo ?? 0)], ["Requested", when(o.refund?.requestedAt)], ["Why", o.closeReason ?? ""]]} />
      <Button
        className="justify-self-start"
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          setError(null);
          const { error } = await api.POST("/api/v1/admin/orders/{id}/retry-refund", { params: { path: { id: o.id } } });
          setBusy(false);
          if (error) return setError(describe(error));
          void queryClient.invalidateQueries({ queryKey: ["admin", "failed-refunds"] });
        }}
      >
        <RotateCcw data-icon="inline-start" /> Try the refund again
      </Button>
      <ErrorAlert message={error} />
    </Card>
  );
}

export default function AdminPayments() {
  return (
    <AdminOnly>
      <AdminPaymentsContent />
    </AdminOnly>
  );
}
