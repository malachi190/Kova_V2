"use client";

import { useQuery } from "@tanstack/react-query";
import { Receipt } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { Empty, PageTitle } from "@/components/market/bits";
import { OrderRows, placed } from "@/components/market/order-list";
import { PageLoading } from "@/components/require-auth";
import { api } from "@/lib/api/client";
import type { OrderStatus } from "@/lib/format";
import { SellerOnly } from "@/components/gates";

const tabs: { label: string; status: OrderStatus[] }[] = [
  { label: "To ship", status: ["SHIP_OVERDUE", "PAID"] },
  { label: "On the way", status: ["SHIPPED"] },
  { label: "Disputed", status: ["DISPUTED"] },
  { label: "Completed", status: ["COMPLETED"] },
  { label: "Cancelled", status: ["REFUNDING", "REFUNDED", "CANCELLED", "EXPIRED"] },
  { label: "All", status: [] },
];

function SellerOrdersContent() {
  const [tab, setTab] = useState(0);
  const orders = useQuery({
    queryKey: ["seller", "orders", tab],
    queryFn: async () => {
      const status = tabs[tab].status;
      const { data, error } = await api.GET("/api/v1/vendor/orders", { params: { query: status.length ? { status } : {} } });
      if (error) throw error;
      return data.items;
    },
  });
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Orders">Ship paid orders before their ship-by date. The money is held by Kova until delivery.</PageTitle>
      <div className="flex gap-1 overflow-x-auto">
        {tabs.map((t, i) => (
          <button
            key={t.label}
            type="button"
            onClick={() => setTab(i)}
            className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", i === tab ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
          >
            {t.label}
          </button>
        ))}
      </div>
      {orders.isLoading ? (
        <PageLoading />
      ) : orders.data?.length ? (
        <OrderRows orders={orders.data} hrefBase="/seller/orders" sub={placed} />
      ) : (
        <Empty icon={Receipt} title="Nothing here">
          Orders in this group will show up here.
        </Empty>
      )}
    </div>
  );
}

export default function SellerOrders() {
  return (
    <SellerOnly>
      <SellerOrdersContent />
    </SellerOnly>
  );
}
