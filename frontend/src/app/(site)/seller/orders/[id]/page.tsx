import { Suspense } from "react";
import { SellerOnly } from "@/components/gates";
import { OrderView } from "@/components/market/order-view";
import { PageLoading } from "@/components/require-auth";

export default function SellerOrderPage({ params }: PageProps<"/seller/orders/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/seller/orders/[id]">, "params">) {
  return (
    <SellerOnly>
      <OrderView id={(await params).id} side="seller" />
    </SellerOnly>
  );
}
