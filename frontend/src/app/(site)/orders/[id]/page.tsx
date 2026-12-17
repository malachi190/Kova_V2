import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderView } from "@/components/market/order-view";
import { PageLoading, RequireAuth } from "@/components/require-auth";

export const metadata: Metadata = { title: "Order" };

export default function OrderPage({ params, searchParams }: PageProps<"/orders/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Resolve({ params, searchParams }: Pick<PageProps<"/orders/[id]">, "params" | "searchParams">) {
  const { id } = await params;
  const returning = (await searchParams).checkout === "done";
  return (
    <RequireAuth>
      <OrderView id={id} side="buyer" returning={returning} />
    </RequireAuth>
  );
}
