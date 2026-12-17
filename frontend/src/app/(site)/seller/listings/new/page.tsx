"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { Card, PageTitle } from "@/components/market/bits";
import { ListingForm } from "@/components/market/listing-form";
import { api } from "@/lib/api/client";
import { sellerKeys } from "@/lib/api/seller";
import { SellerOnly } from "@/components/gates";

function NewListingContent() {
  const router = useRouter();
  const queryClient = useQueryClient();
  return (
    <div className="grid max-w-3xl animate-rise gap-6">
      <PageTitle title="New listing">Save it as a draft, then add photos and publish.</PageTitle>
      <Card>
        <ListingForm
          submitLabel="Save and add photos"
          onSubmit={async (body) => {
            const { data, error } = await api.POST("/api/v1/vendor/listings", { body });
            if (data) {
              void queryClient.invalidateQueries({ queryKey: sellerKeys.listings });
              router.push(`/seller/listings/${data.id}`);
            }
            return { error };
          }}
        />
      </Card>
    </div>
  );
}

export default function NewListing() {
  return (
    <SellerOnly>
      <NewListingContent />
    </SellerOnly>
  );
}
