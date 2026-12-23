"use client";

import { AlertTriangle, ArrowRight, Banknote, CircleCheck, CreditCard, Flag, Landmark, MessagesSquare, Scale, UserRoundX, Vault, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { PageTitle } from "@/components/market/bits";
import { useAdminDisputes, useAdminWithdrawals, useEscrowOverview, useFailedRefunds, useFlaggedChats, useHeldPayments, useModeration, usePayoutChanges, useReconciliation, useReportedPeople } from "@/lib/api/admin";
import { day, naira } from "@/lib/format";
import { AdminOnly } from "@/components/gates";

function AdminHomeContent() {
  const withdrawals = useAdminWithdrawals("AWAITING_APPROVAL");
  const disputes = useAdminDisputes("AWAITING_ADMIN");
  const payouts = usePayoutChanges(false);
  const held = useHeldPayments();
  const failed = useFailedRefunds();
  const reported = useModeration("REPORTED");
  const people = useReportedPeople("REPORTED");
  const chats = useFlaggedChats();
  const recon = useReconciliation();
  const last = recon.data?.[0];
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Today">What needs a person to look at it.</PageTitle>
      <EscrowStrip />
      <div className="grid gap-3 sm:grid-cols-2">
        <Tile href="/admin/withdrawals" icon={Banknote} count={withdrawals.data?.length} label="withdrawals to approve" />
        <Tile href="/admin/payout-changes" icon={Landmark} count={payouts.data?.length} label="payout accounts to review" />
        <Tile href="/admin/disputes" icon={AlertTriangle} count={disputes.data?.length} label="disputes to decide" />
        <Tile href="/admin/moderation" icon={Flag} count={reported.data?.length} label="reported listings to check" />
        <Tile href="/admin/people" icon={UserRoundX} count={people.data?.length} label="reported people to check" />
        <Tile href="/admin/chats" icon={MessagesSquare} count={chats.data?.length} label="flagged chats to check" />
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

/** A one-line view of the escrow page: held, available, processing. */
function EscrowStrip() {
  const escrow = useEscrowOverview();
  const t = escrow.data;
  return (
    <Link href="/admin/escrow" className="flex flex-wrap items-center gap-x-8 gap-y-3 rounded-3xl bg-forest p-5 text-white hover:bg-forest/95">
      <span className="grid size-12 place-items-center rounded-2xl bg-white/10 text-sun">
        <Vault className="size-6" aria-hidden />
      </span>
      {[
        ["Held in escrow", t?.heldKobo],
        ["Available to sellers", t?.availableKobo],
        ["Processing", t?.processingKobo],
      ].map(([label, kobo]) => (
        <span key={label as string} className="grid">
          <span className="text-sm text-white/70">{label}</span>
          <span className="font-display text-xl font-bold">{kobo === undefined ? "…" : naira(kobo as number)}</span>
        </span>
      ))}
      <span className="ml-auto flex items-center gap-1 text-sm font-semibold text-sun">
        Open escrow <ArrowRight className="size-4" aria-hidden />
      </span>
    </Link>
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
