"use client";

import { AlertTriangle, ChevronRight } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { cn } from "cn";
import { Empty, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { useAdminDisputes } from "@/lib/api/admin";
import { disputeReason, naira, relative, type Schemas } from "@/lib/format";
import { AdminOnly } from "@/components/gates";

const filters: { label: string; status?: Schemas["DisputeView"]["status"] }[] = [
  { label: "To decide", status: "AWAITING_ADMIN" },
  { label: "Waiting for seller", status: "AWAITING_SELLER" },
  { label: "Resolved", status: "RESOLVED" },
  { label: "All" },
];

function AdminDisputesContent() {
  const [f, setF] = useState(0);
  const list = useAdminDisputes(filters[f].status);
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Disputes">Read both sides, look at the photos, then release or refund. Aim to decide within 72 hours.</PageTitle>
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
        <ul className="grid gap-2">
          {list.data.map(({ dispute: d, buyerDisputesLost, sellerDisputesLost }) => (
            <li key={d.id}>
              <Link href={`/admin/disputes/${d.id}`} className="flex items-center gap-4 rounded-3xl bg-card p-4 ring-1 ring-black/5 hover:bg-mint/40">
                <div className="grid min-w-0 flex-1 gap-1">
                  <span className="truncate font-semibold">{d.title}</span>
                  <span className="text-sm text-muted-foreground">
                    {d.ref} · {disputeReason[d.reason]} · {naira(d.priceKobo)} · opened {relative(d.createdAt)}
                  </span>
                </div>
                {buyerDisputesLost + sellerDisputesLost > 0 ? <Pill tone="danger">History</Pill> : null}
                <ChevronRight className="size-4 text-muted-foreground" />
              </Link>
            </li>
          ))}
        </ul>
      ) : (
        <Empty icon={AlertTriangle} title="Nothing here">
          All clear.
        </Empty>
      )}
    </div>
  );
}

export default function AdminDisputes() {
  return (
    <AdminOnly>
      <AdminDisputesContent />
    </AdminOnly>
  );
}
