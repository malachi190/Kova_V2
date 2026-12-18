import { Suspense } from "react";
import { AdminOnly } from "@/components/gates";
import { PageLoading } from "@/components/require-auth";
import { AdminOrder } from "./order";

export default function AdminOrderPage({ params }: PageProps<"/admin/orders/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/admin/orders/[id]">, "params">) {
  return (
    <AdminOnly>
      <AdminOrder id={(await params).id} />
    </AdminOnly>
  );
}
