import { Suspense } from "react";
import { AdminOnly } from "@/components/gates";
import { PageLoading } from "@/components/require-auth";
import { ResolveDispute } from "./resolve";

export default function AdminDisputePage({ params }: PageProps<"/admin/disputes/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/admin/disputes/[id]">, "params">) {
  return (
    <AdminOnly>
      <ResolveDispute id={(await params).id} />
    </AdminOnly>
  );
}
