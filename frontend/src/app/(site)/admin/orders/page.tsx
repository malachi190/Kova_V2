"use client";

import { useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { AdminOnly } from "@/components/gates";
import { PageLoading } from "@/components/require-auth";
import { PageTitle } from "@/components/market/bits";
import { OrderBrowser } from "@/components/market/order-browser";
import { when, type OrderStatus } from "@/lib/format";

const tabs: { label: string; status: OrderStatus[] }[] = [
  { label: "All", status: [] },
  { label: "Needs attention", status: ["SHIP_OVERDUE", "DISPUTED", "REFUNDING"] },
  { label: "To ship", status: ["PAID"] },
  { label: "Shipped", status: ["SHIPPED"] },
  { label: "Delivered", status: ["DELIVERED"] },
  { label: "Awaiting payment", status: ["PENDING_PAYMENT"] },
  { label: "Completed", status: ["COMPLETED"] },
  { label: "Closed", status: ["EXPIRED", "CANCELLED", "REFUNDED"] },
];

export default function AdminOrders() {
  return (
    <AdminOnly>
      <Suspense fallback={<PageLoading />}>
        <Orders />
      </Suspense>
    </AdminOnly>
  );
}

/** Reads ?q= (e.g. "Orders" from the escrow page), so it sits inside Suspense. */
function Orders() {
  const initialQuery = useSearchParams().get("q") ?? "";
  return (
    <>
      <div className="grid animate-rise gap-6">
        <PageTitle title="Orders">Every order on Kova, newest first. Open one to see the money, the buyer and its full history.</PageTitle>
        <OrderBrowser
          scope="admin"
          tabs={tabs}
          hrefBase="/admin/orders"
          sub={(o) => `${o.ref} · ${o.storeName} · ${when(o.createdAt)}`}
          placeholder="Order number (KV-…), item, buyer's email, delivery name or store"
          emptyHint="Orders in this state will show up here."
          initialQuery={initialQuery}
        />
      </div>
    </>
  );
}
