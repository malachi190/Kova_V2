"use client";

import { AlertTriangle, ArrowRight, Banknote, CircleCheck, CreditCard, Scale, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { PageTitle } from "@/components/market/bits";
import { useAdminDisputes, useAdminWithdrawals, useFailedRefunds, useHeldPayments, useReconciliation } from "@/lib/api/admin";
import { day } from "@/lib/format";
import { AdminOnly } from "@/components/gates";

function AdminHomeContent() {
  const withdrawals = useAdminWithdrawals("AWAITING_APPROVAL");
  const disputes = useAdminDisputes("AWAITING_ADMIN");
  const held = useHeldPayments();
  const failed = useFailedRefunds();
  const recon = useReconciliation();
  const last = recon.data?.[0];
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Today">What needs a person to look at it.</PageTitle>
      <div className="grid gap-3 sm:grid-cols-2">
        <Tile href="/admin/withdrawals" icon={Banknote} count={withdrawals.data?.length} label="withdrawals to approve" />
        <Tile href="/admin/disputes" icon={AlertTriangle} count={disputes.data?.length} label="disputes to decide" />
        <Tile href="/admin/payments" icon={CreditCard} count={(held.data?.length ?? 0) + (failed.data?.length ?? 0)} label="payments or refunds stuck" />
        <Link href="/admin/reconciliation" className="flex items-center gap-4 rounded-3xl bg-card p-5 ring-1 ring-black/5 hover:bg-mint/40">
          <span className={`grid size-12 place-items-center rounded-2xl ${!last ? "bg-muted" : last.status === "OK" ? "bg-mint text-forest" : "bg-destructive/10 text-destructive"}`}>
            {last?.status === "OK" ? <CircleCheck className="size-6" /> : <Scale className="size-6" />}
          </span>
          <span className="flex-1">
            <span className="block font-bold">{last ? (last.status === "OK" ? "Books balance" : `Reconciliation: ${last.status.toLowerCase()}`) : "No reconciliation yet"}</span>
            <span className="text-sm text-muted-foreground">{last ? `Last checked ${day(last.day)}` : "Runs nightly at 02:00"}</span>
          </span>
          <ArrowRight className="size-4 text-muted-foreground" />
        </Link>
      </div>
    </div>
  );
}

function Tile({ href, icon: Icon, count, label }: { href: string; icon: LucideIcon; count?: number; label: string }) {
  const n = count ?? 0;
  return (
    <Link href={href} className="flex items-center gap-4 rounded-3xl bg-card p-5 ring-1 ring-black/5 hover:bg-mint/40">
      <span className={`grid size-12 place-items-center rounded-2xl ${n ? "bg-sun text-forest" : "bg-muted text-muted-foreground"}`}>
        <Icon className="size-6" />
      </span>
      <span className="flex-1">
        <span className="block font-display text-2xl font-bold">{count === undefined ? "…" : n}</span>
        <span className="text-sm text-muted-foreground">{label}</span>
      </span>
      <ArrowRight className="size-4 text-muted-foreground" />
    </Link>
  );
}

export default function AdminHome() {
  return (
    <AdminOnly>
      <AdminHomeContent />
    </AdminOnly>
  );
}
