"use client";

import { PageTitle } from "@/components/market/bits";
import { OrderBrowser } from "@/components/market/order-browser";
import { placed } from "@/components/market/order-list";
import type { OrderStatus } from "@/lib/format";
import { SellerOnly } from "@/components/gates";

const tabs: { label: string; status: OrderStatus[] }[] = [
  { label: "To ship", status: ["SHIP_OVERDUE", "PAID"] },
  { label: "On the way", status: ["SHIPPED"] },
  { label: "Delivered", status: ["DELIVERED"] },
  { label: "Disputed", status: ["DISPUTED"] },
  { label: "Completed", status: ["COMPLETED"] },
  { label: "Cancelled", status: ["REFUNDING", "REFUNDED", "CANCELLED", "EXPIRED"] },
  { label: "All", status: [] },
];

export default function SellerOrders() {
  return (
    <SellerOnly>
      <div className="grid animate-rise gap-6">
        <PageTitle title="Orders">Ship paid orders before their ship-by date. The money is held by Kova until delivery.</PageTitle>
        <OrderBrowser
          scope="seller"
          tabs={tabs}
          hrefBase="/seller/orders"
          sub={placed}
          placeholder="Order number (KV-…), item or buyer's name"
          emptyHint="Orders in this group will show up here."
        />
      </div>
    </SellerOnly>
  );
}
