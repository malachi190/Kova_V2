import { Suspense } from "react";
import { SellerOnly } from "@/components/gates";
import { PageLoading } from "@/components/require-auth";
import { EditListing } from "./edit";

export default function EditListingPage({ params }: PageProps<"/seller/listings/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/seller/listings/[id]">, "params">) {
  return (
    <SellerOnly>
      <EditListing id={(await params).id} />
    </SellerOnly>
  );
}
