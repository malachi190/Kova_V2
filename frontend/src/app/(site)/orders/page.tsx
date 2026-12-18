"use client";

import { useQuery } from "@tanstack/react-query";
import { ShoppingBag } from "lucide-react";
import Link from "next/link";
import { Empty, PageTitle } from "@/components/market/bits";
import { OrderRows } from "@/components/market/order-list";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { api } from "@/lib/api/client";

export default function OrdersPage() {
  return (
    <RequireAuth>
      <Orders />
    </RequireAuth>
  );
}

function Orders() {
  const orders = useQuery({
    queryKey: ["orders"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/orders");
      if (error) throw error;
      return data.items;
    },
  });
  if (orders.isLoading) return <PageLoading />;
  const items = orders.data ?? [];
  return (
    <div className="mx-auto grid max-w-3xl animate-rise gap-6 px-4 py-10 sm:px-6">
      <PageTitle title="Your orders">Every payment is held by Kova until you confirm delivery.</PageTitle>
      {items.length ? (
        <OrderRows orders={items} hrefBase="/orders" sub={(o) => `${o.storeName} · ${o.ref}`} />
      ) : (
        <Empty icon={ShoppingBag} title="No orders yet">
          <p className="mb-4">When you buy something, you can follow it here.</p>
          <Link href="/" className={buttonVariants()}>
            <ShoppingBag data-icon="inline-start" /> Start shopping
          </Link>
        </Empty>
      )}
    </div>
  );
}
