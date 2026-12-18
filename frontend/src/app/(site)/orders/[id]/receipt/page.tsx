import type { Metadata } from "next";
import { Suspense } from "react";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { Receipt } from "./receipt";

export const metadata: Metadata = { title: "Receipt" };

export default function ReceiptPage({ params }: PageProps<"/orders/[id]/receipt">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/orders/[id]/receipt">, "params">) {
  const { id } = await params;
  return (
    <RequireAuth>
      <Receipt id={id} />
    </RequireAuth>
  );
}
