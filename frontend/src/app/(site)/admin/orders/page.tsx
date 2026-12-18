"use client";

import { PackageSearch, Search } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { AdminOnly } from "@/components/gates";
import { Empty, PageTitle } from "@/components/market/bits";
import { OrderRows } from "@/components/market/order-list";
import { PageLoading } from "@/components/require-auth";
import { useAdminOrders } from "@/lib/api/admin";
import { when, type Schemas } from "@/lib/format";

type Status = Schemas["OrderView"]["status"];

const filters: { label: string; statuses?: Status[] }[] = [
  { label: "All" },
  { label: "Needs attention", statuses: ["SHIP_OVERDUE", "DISPUTED", "REFUNDING"] },
  { label: "To ship", statuses: ["PAID"] },
  { label: "Shipped", statuses: ["SHIPPED"] },
  { label: "Awaiting payment", statuses: ["PENDING_PAYMENT"] },
  { label: "Completed", statuses: ["COMPLETED"] },
  { label: "Closed", statuses: ["EXPIRED", "CANCELLED", "REFUNDED"] },
];

function AdminOrdersContent() {
  const [f, setF] = useState(0);
  const [q, setQ] = useState("");
  const list = useAdminOrders(filters[f].statuses);
  const term = q.trim().toLowerCase();
  const shown = (list.data ?? []).filter(
    (o) => !term || [o.ref, o.title, o.storeName].some((s) => s?.toLowerCase().includes(term)),
  );

  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Orders">Every order on Kova, newest first. Open one to see the money, the buyer and its full history.</PageTitle>
      <div className="grid gap-3">
        <label className="relative flex items-center">
          <Search className="pointer-events-none absolute left-4 size-[18px] text-muted-foreground" aria-hidden />
          <input
            type="search"
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="Find by order number (KV-…), item or store"
            aria-label="Find an order"
            className="h-11 w-full rounded-full border border-input bg-card pr-4 pl-11 text-[15px] outline-none focus-visible:border-primary focus-visible:ring-4 focus-visible:ring-primary/15"
          />
        </label>
        <div className="flex gap-1 overflow-x-auto">
          {filters.map((x, i) => (
            <button
              key={x.label}
              type="button"
              onClick={() => setF(i)}
              className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", i === f ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
            >
              {x.label}
            </button>
          ))}
        </div>
      </div>
      {list.isLoading ? (
        <PageLoading />
      ) : shown.length ? (
        <>
          <OrderRows orders={shown} hrefBase="/admin/orders" sub={(o) => `${o.ref} · ${o.storeName} · ${when(o.createdAt)}`} />
          {list.data?.length === 200 ? (
            <p className="text-center text-sm text-muted-foreground">Showing the newest 200. Pick a status to narrow it down.</p>
          ) : null}
        </>
      ) : (
        <Empty icon={PackageSearch} title={term ? "No order matches" : "No orders here"}>
          {term ? "Check the order number, or try the item or store name." : "Orders in this state will show up here."}
        </Empty>
      )}
    </div>
  );
}

export default function AdminOrders() {
  return (
    <AdminOnly>
      <AdminOrdersContent />
    </AdminOnly>
  );
}
