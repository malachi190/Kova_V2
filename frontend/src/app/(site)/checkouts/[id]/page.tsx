import type { Metadata } from "next";
import { Suspense } from "react";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { CheckoutStatus } from "./checkout-status";

export const metadata: Metadata = { title: "Your payment" };

export default function CheckoutStatusPage({ params, searchParams }: PageProps<"/checkouts/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Resolve({ params, searchParams }: Pick<PageProps<"/checkouts/[id]">, "params" | "searchParams">) {
  const { id } = await params;
  const returning = (await searchParams).checkout === "done";
  return (
    <RequireAuth>
      <CheckoutStatus id={id} returning={returning} />
    </RequireAuth>
  );
}
