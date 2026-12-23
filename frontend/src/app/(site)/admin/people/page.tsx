"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Ban, Check, EyeOff, RotateCcw, UserRoundX, X } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { cn } from "cn";
import { AdminOnly } from "@/components/gates";
import { Card, Empty, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { useReportedPeople } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { personReportReason, relative, type Schemas } from "@/lib/format";

type Person = Schemas["ReportedPerson"];
type Report = Schemas["PersonReportView"];

function PeopleContent() {
  const [queue, setQueue] = useState<"REPORTED" | "SUSPENDED">("REPORTED");
  const list = useReportedPeople(queue);
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="People">Sellers, buyers and reviewers someone reported. Nothing happens to them until you decide.</PageTitle>
      <div className="flex gap-1">
        {(["REPORTED", "SUSPENDED"] as const).map((q) => (
          <button
            key={q}
            type="button"
            aria-pressed={q === queue}
            onClick={() => setQueue(q)}
            className={cn("rounded-full px-4 py-2 text-sm font-semibold", q === queue ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
          >
            {q === "REPORTED" ? "Reported" : "Suspended"}
          </button>
        ))}
      </div>
      {list.isPending ? (
        <PageLoading />
      ) : list.isError ? (
        <p className="text-destructive">{describe(list.error)}</p>
      ) : list.data.length ? (
        <ul className="grid gap-3">
          {list.data.map((p) => (
            <li key={p.userId}>
              <PersonCard person={p} />
            </li>
          ))}
        </ul>
      ) : (
        <Empty icon={UserRoundX} title={queue === "REPORTED" ? "No open reports" : "Nobody is suspended"}>
          {queue === "REPORTED" ? "All clear." : "Accounts an admin suspends show up here."}
        </Empty>
      )}
    </div>
  );
}

function PersonCard({ person: p }: { person: Person }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [suspending, setSuspending] = useState(false);
  const [reason, setReason] = useState("");
  const path = { params: { path: { userId: p.userId } } };

  async function run(call: Promise<{ error?: unknown }>) {
    setBusy(true);
    setError(null);
    const { error } = await call;
    setBusy(false);
    if (error) return setError(describe(error));
    void queryClient.invalidateQueries({ queryKey: ["admin", "people"] });
  }

  const open = p.reports.filter((r) => r.status === "OPEN");
  const past = p.reports.filter((r) => r.status !== "OPEN");
  return (
    <Card className="grid gap-4">
      <div className="grid gap-1">
        <span className="flex flex-wrap items-center gap-2">
          <span className="text-lg font-bold">
            {p.vendorId ? (
              p.suspendedAt ? p.storeName : <Link href={`/stores/${p.vendorId}`} className="hover:underline">{p.storeName}</Link>
            ) : (
              p.name
            )}
          </span>
          <Pill tone="muted">{p.vendorId ? "Seller" : "Buyer"}</Pill>
          {p.suspendedAt ? <Pill tone="danger">Suspended</Pill> : null}
        </span>
        <span className="text-sm break-all text-muted-foreground">
          {p.name} · {p.email}
        </span>
        <span className="text-sm text-muted-foreground">
          Disputes lost: {p.disputesLostAsBuyer} as buyer{p.vendorId ? `, ${p.disputesLostAsSeller} as seller` : ""}
        </span>
      </div>
      {p.suspendedAt ? (
        <p className="text-sm">
          <span className="font-semibold">Suspended {relative(p.suspendedAt)}:</span> {p.suspendedReason}
        </p>
      ) : null}
      {open.length ? <Reports reports={open} busy={busy} run={run} /> : null}
      {past.length ? (
        <details className="text-sm">
          <summary className="cursor-pointer font-semibold">
            {past.length} earlier {past.length === 1 ? "report" : "reports"}
          </summary>
          <div className="mt-2">
            <Reports reports={past} busy={busy} run={run} />
          </div>
        </details>
      ) : null}
      {error ? <p role="alert" className="text-sm text-destructive">{error}</p> : null}
      {p.suspendedAt ? (
        <Button variant="outline" className="justify-self-start" disabled={busy} onClick={() => run(api.POST("/api/v1/admin/people/{userId}/reinstate", path))}>
          <RotateCcw data-icon="inline-start" /> Lift the suspension
        </Button>
      ) : suspending ? (
        <form
          className="grid gap-3"
          onSubmit={(e) => {
            e.preventDefault();
            void run(api.POST("/api/v1/admin/people/{userId}/suspend", { ...path, body: { reason } }));
          }}
        >
          <p className="text-sm text-muted-foreground">They&apos;re signed out and can&apos;t sign in. Their listings go off sale. Orders already paid for carry on.</p>
          <Textarea value={reason} onChange={(e) => setReason(e.target.value)} required minLength={5} maxLength={500} aria-label="Reason, emailed to them" placeholder="Why? We email them this." />
          <div className="flex gap-2">
            <Button type="submit" variant="destructive" disabled={busy}>
              <Ban data-icon="inline-start" /> Suspend account
            </Button>
            <Button type="button" variant="ghost" onClick={() => setSuspending(false)}>
              <X data-icon="inline-start" /> Cancel
            </Button>
          </div>
        </form>
      ) : (
        <div className="flex flex-wrap gap-2">
          <Button variant="destructive" onClick={() => setSuspending(true)}>
            <Ban data-icon="inline-start" /> Suspend…
          </Button>
          <Button variant="outline" disabled={busy} onClick={() => run(api.POST("/api/v1/admin/people/{userId}/close-reports", { ...path, body: { upheld: true } }))}>
            <Check data-icon="inline-start" /> Noted, no suspension
          </Button>
          <Button variant="outline" disabled={busy} onClick={() => run(api.POST("/api/v1/admin/people/{userId}/close-reports", { ...path, body: { upheld: false } }))}>
            <Check data-icon="inline-start" /> Nothing wrong
          </Button>
        </div>
      )}
    </Card>
  );
}

const outcome: Record<string, string> = { UPHELD: "upheld", DISMISSED: "nothing wrong" };

function Reports({ reports, busy, run }: { reports: Report[]; busy: boolean; run: (call: Promise<{ error?: unknown }>) => void }) {
  return (
    <ul className="grid gap-3">
      {reports.map((r, i) => (
        <li key={i} className="grid gap-1.5 text-sm">
          <span className="flex flex-wrap items-baseline gap-2">
            <Pill tone={r.status === "OPEN" ? "danger" : "muted"}>{personReportReason[r.reason]}</Pill>
            <Where report={r} />
            <span className="text-xs text-muted-foreground">
              {relative(r.createdAt)}
              {outcome[r.status] ? ` · ${outcome[r.status]}` : ""}
            </span>
          </span>
          {r.note ? <p className="break-words">{r.note}</p> : null}
          {r.reviewText ? (
            <div className="grid gap-2 rounded-2xl bg-muted px-4 py-3">
              <p className="break-words whitespace-pre-line">{r.reviewText}</p>
              {r.reviewHidden ? (
                <Button variant="outline" size="sm" className="justify-self-start" disabled={busy} onClick={() => run(api.POST("/api/v1/admin/reviews/{id}/show", { params: { path: { id: r.contextId } } }))}>
                  <RotateCcw data-icon="inline-start" /> Show it again
                </Button>
              ) : (
                <Button
                  variant="outline"
                  size="sm"
                  className="justify-self-start"
                  disabled={busy}
                  onClick={() => run(api.POST("/api/v1/admin/reviews/{id}/hide", { params: { path: { id: r.contextId } }, body: { reason: personReportReason[r.reason] } }))}
                >
                  <EyeOff data-icon="inline-start" /> Take the review down
                </Button>
              )}
            </div>
          ) : null}
        </li>
      ))}
    </ul>
  );
}

function Where({ report: r }: { report: Report }) {
  if (r.context === "ORDER") {
    return (
      <Link href={`/admin/orders/${r.contextId}`} className="font-semibold text-primary hover:underline">
        On an order
      </Link>
    );
  }
  if (r.context === "CHAT") {
    return (
      <Link href={`/admin/chats/${r.contextId}`} className="font-semibold text-primary hover:underline">
        In a chat
      </Link>
    );
  }
  return <span className="font-semibold">{r.context === "STORE" ? "On their store page" : "For a review"}</span>;
}

export default function AdminPeople() {
  return (
    <AdminOnly>
      <PeopleContent />
    </AdminOnly>
  );
}
