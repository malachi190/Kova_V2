"use client";

import { useInfiniteQuery } from "@tanstack/react-query";
import { ArrowRight, Banknote, ChevronDown, CircleCheck, Coins, Hourglass, Landmark, Loader2, Package, Scale, Search, Send, Undo2, Vault, Wallet } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { cn } from "cn";
import { AdminOnly } from "@/components/gates";
import { Empty, PageTitle, Stat } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { useEscrowOverview, useReconciliation } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { day, naira } from "@/lib/format";

type Filter = "ALL" | "HELD" | "AVAILABLE" | "PROCESSING" | "PAID_OUT";

const tabs: { filter: Filter; label: string }[] = [
  { filter: "ALL", label: "All sellers" },
  { filter: "HELD", label: "Money held" },
  { filter: "AVAILABLE", label: "Available" },
  { filter: "PROCESSING", label: "Processing" },
  { filter: "PAID_OUT", label: "Paid out" },
];

function EscrowContent() {
  const totals = useEscrowOverview();
  const recon = useReconciliation();
  const last = recon.data?.[0];

  return (
    <div className="grid animate-rise gap-8">
      <PageTitle
        title="Escrow"
        actions={
          <Link href="/admin/reconciliation" className="flex items-center gap-2 rounded-full bg-card px-4 py-2 text-sm font-semibold ring-1 ring-black/5 hover:bg-mint/40">
            {last?.status === "OK" ? <CircleCheck className="size-4 text-leaf" aria-hidden /> : <Scale className="size-4" aria-hidden />}
            {last ? (last.status === "OK" ? `Books balanced · ${day(last.day)}` : `Reconciliation: ${last.status.toLowerCase()}`) : "Not reconciled yet"}
          </Link>
        }
      >
        Where sellers&apos; money is right now, straight from the ledger. Money moves only through orders, disputes and withdrawals.
      </PageTitle>

      {totals.isLoading ? (
        <PageLoading />
      ) : !totals.data ? (
        <p className="text-destructive">{describe(totals.error)}</p>
      ) : (
        <>
          <section aria-label="Money right now" className="grid gap-3">
            <Flow />
            <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
              <Stat icon={Vault} tone="sun" label="Held in escrow" value={naira(totals.data.heldKobo)} hint="Paid orders waiting for delivery or confirmation" />
              <Stat icon={Wallet} label="Available to sellers" value={naira(totals.data.availableKobo)} hint="Released, not withdrawn yet" />
              <Stat icon={Hourglass} tone="sun" label="Withdrawals processing" value={naira(totals.data.processingKobo)} hint="On the way to sellers' banks" />
              <Stat icon={Send} tone="forest" label="Paid out" value={naira(totals.data.paidOutKobo)} hint="Reached sellers' banks, all time" />
            </div>
          </section>
          <section aria-label="All time" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <Stat icon={ArrowRight} tone="muted" label="Released from escrow" value={naira(totals.data.releasedKobo)} hint="All time" />
            <Stat icon={Undo2} tone="muted" label="Refunded to buyers" value={naira(totals.data.refundedKobo)} hint="Item price, all time" />
            <Stat icon={Coins} tone="muted" label="Kova fees kept" value={naira(totals.data.feeRevenueKobo)} hint="After transfer costs" />
            <Stat icon={Landmark} tone="muted" label="Paystack balance" value={naira(totals.data.paystackBalanceKobo)} hint="What the books expect" />
          </section>
        </>
      )}

      <Sellers />
    </div>
  );
}

/** Buyer pays → Held → Released → Available → Processing → Paid out. */
function Flow() {
  const steps = ["Buyer pays", "Held", "Released", "Available", "Processing", "Paid out"];
  return (
    <ol className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
      {steps.map((s, i) => (
        <li key={s} className="flex items-center gap-2">
          <span className={cn("font-semibold", i === 1 && "text-forest")}>{s}</span>
          {i < steps.length - 1 ? <ArrowRight className="size-3.5" aria-hidden /> : null}
        </li>
      ))}
    </ol>
  );
}

function Sellers() {
  const [filter, setFilter] = useState<Filter>("HELD");
  const [typed, setTyped] = useState("");
  const [q, setQ] = useState("");
  useEffect(() => {
    const t = setTimeout(() => setQ(typed.trim()), 300);
    return () => clearTimeout(t);
  }, [typed]);

  const list = useInfiniteQuery({
    queryKey: ["admin", "escrow", "sellers", filter, q],
    initialPageParam: null as string | null,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.GET("/api/v1/admin/escrow/sellers", {
        params: { query: { filter, ...(q ? { q } : {}), cursor: pageParam ?? undefined } },
      });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? null,
  });
  const rows = list.data?.pages.flatMap((p) => p.items) ?? [];
  const highlight: Record<Filter, string | null> = { ALL: "owed", HELD: "held", AVAILABLE: "available", PROCESSING: "processing", PAID_OUT: "paidOut" };

  return (
    <section aria-labelledby="sellers" className="grid gap-4">
      <h2 id="sellers" className="text-xl font-bold">
        Sellers
      </h2>
      <label className="relative flex items-center">
        <Search className="pointer-events-none absolute left-4 size-[18px] text-muted-foreground" aria-hidden />
        <input
          type="search"
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
          maxLength={100}
          placeholder="Find a store"
          aria-label="Find a store"
          className="h-11 w-full rounded-full border border-input bg-card pr-4 pl-11 text-[15px] outline-none focus-visible:border-primary focus-visible:ring-4 focus-visible:ring-primary/15"
        />
      </label>
      <div className="flex gap-1 overflow-x-auto">
        {tabs.map((t) => (
          <button
            key={t.filter}
            type="button"
            onClick={() => setFilter(t.filter)}
            className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", t.filter === filter ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
          >
            {t.label}
          </button>
        ))}
      </div>

      {list.isPending ? (
        <PageLoading />
      ) : list.isError ? (
        <p className="text-destructive">{describe(list.error)}</p>
      ) : rows.length === 0 ? (
        <Empty icon={Banknote} title={q ? "No store matches" : "No sellers here"}>
          {q ? "Check the store name, or try another tab." : "Sellers with money in this state will show up here."}
        </Empty>
      ) : (
        <>
          <div className="overflow-x-auto rounded-3xl bg-card ring-1 ring-black/5">
            <table className="w-full min-w-[760px] text-sm">
              <thead>
                <tr className="border-b text-left text-muted-foreground">
                  <th className="px-5 py-3 font-semibold">Store</th>
                  {[
                    ["held", "Held"],
                    ["available", "Available"],
                    ["processing", "Processing"],
                    ["paidOut", "Paid out"],
                    ["owed", "Kova owes"],
                  ].map(([key, label]) => (
                    <th key={key} className={cn("px-4 py-3 text-right font-semibold", highlight[filter] === key && "text-forest")}>
                      {label}
                    </th>
                  ))}
                  <th className="px-4 py-3">
                    <span className="sr-only">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.vendorId} className="border-b last:border-0">
                    <td className="px-5 py-3 font-semibold">{r.storeName}</td>
                    <Amount kobo={r.heldKobo} strong={highlight[filter] === "held"} />
                    <Amount kobo={r.availableKobo} strong={highlight[filter] === "available"} />
                    <Amount kobo={r.processingKobo} strong={highlight[filter] === "processing"} />
                    <Amount kobo={r.paidOutKobo} strong={highlight[filter] === "paidOut"} />
                    <Amount kobo={r.owedKobo} strong={highlight[filter] === "owed"} />
                    <td className="px-4 py-3">
                      <div className="flex justify-end gap-1">
                        <Link
                          href={`/admin/orders?q=${encodeURIComponent(r.storeName)}`}
                          className="flex items-center gap-1 rounded-full px-3 py-1.5 font-semibold whitespace-nowrap text-primary hover:bg-mint/50"
                        >
                          <Package className="size-4" aria-hidden /> Orders
                        </Link>
                        {r.processingKobo > 0 ? (
                          <Link href="/admin/withdrawals" className="flex items-center gap-1 rounded-full px-3 py-1.5 font-semibold whitespace-nowrap text-primary hover:bg-mint/50">
                            <Banknote className="size-4" aria-hidden /> Withdrawals
                          </Link>
                        ) : null}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {list.hasNextPage ? (
            <Button variant="outline" className="justify-self-center" disabled={list.isFetchingNextPage} onClick={() => list.fetchNextPage()}>
              {list.isFetchingNextPage ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <ChevronDown data-icon="inline-start" />}
              Load more
            </Button>
          ) : null}
        </>
      )}
    </section>
  );
}

function Amount({ kobo, strong }: { kobo: number; strong?: boolean }) {
  return (
    <td className={cn("px-4 py-3 text-right whitespace-nowrap tabular-nums", kobo === 0 ? "text-muted-foreground/60" : strong ? "font-bold text-forest" : "")}>
      {kobo === 0 ? "—" : naira(kobo)}
    </td>
  );
}

export default function AdminEscrow() {
  return (
    <AdminOnly>
      <EscrowContent />
    </AdminOnly>
  );
}
