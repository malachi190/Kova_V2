import type { Metadata } from "next";
import { Suspense } from "react";
import { PageLoading } from "@/components/require-auth";
import { Checkout } from "./checkout";

export const metadata: Metadata = { title: "Checkout" };

export default function CheckoutPage({ params, searchParams }: PageProps<"/checkout/[listingId]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Resolve({ params, searchParams }: Pick<PageProps<"/checkout/[listingId]">, "params" | "searchParams">) {
  const { listingId } = await params;
  const qty = Number((await searchParams).qty);
  return <Checkout listingId={listingId} quantity={Number.isInteger(qty) && qty >= 1 && qty <= 10 ? qty : 1} />;
}
