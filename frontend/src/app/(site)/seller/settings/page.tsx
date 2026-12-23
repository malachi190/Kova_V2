"use client";

import { BadgeCheck, Fingerprint, Landmark, PencilLine, Store } from "lucide-react";
import Link from "next/link";
import { Card, Facts, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { useVendorProfile } from "@/lib/api/queries";
import { day } from "@/lib/format";
import { SellerOnly } from "@/components/gates";
import { PayoutChange } from "./payout-change";

function SellerSettingsContent() {
  const store = useVendorProfile(true);
  if (store.isLoading) return <PageLoading />;
  const s = store.data;
  if (!s) {
    return (
      <Link href="/vendor/onboarding" className={buttonVariants()}>
        <Store data-icon="inline-start" /> Set up your store
      </Link>
    );
  }
  const verified = s.kyc.status === "VERIFIED";
  const paid = s.bankAccount.status === "VERIFIED";
  return (
    <div className="grid max-w-3xl animate-rise gap-6">
      <PageTitle title="Settings">Your store, identity and where your money goes.</PageTitle>
      <Card className="grid gap-3">
        <h2 className="flex items-center gap-2 text-lg font-bold">
          <Store className="size-5 text-leaf" aria-hidden /> Store
        </h2>
        {verified ? (
          <Link href={`/stores/${s.id}`} className="w-fit text-sm font-semibold text-primary hover:underline">
            See your store the way buyers do
          </Link>
        ) : null}
        <Facts
          rows={[
            ["Store name", s.storeName],
            ["Legal name", [s.firstName, s.middleName, s.lastName].filter(Boolean).join(" ")],
            ["Seller level", s.tier === "NEW" ? "New (limits lift after 5 completed orders)" : "Established"],
          ]}
        />
      </Card>
      <Card className="grid gap-3">
        <div className="flex items-center justify-between gap-2">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Fingerprint className="size-5 text-leaf" aria-hidden /> Identity
          </h2>
          <Pill tone={verified ? "mint" : "sun"}>
            {verified ? (
              <>
                <BadgeCheck className="size-3.5" aria-hidden /> Verified
              </>
            ) : (
              s.kyc.status.charAt(0) + s.kyc.status.slice(1).toLowerCase().replace("_", " ")
            )}
          </Pill>
        </div>
        {verified ? <Facts rows={[["BVN", `ending ${s.kyc.bvnLast4}`], ["Verified", day(s.kyc.verifiedAt)]]} /> : null}
      </Card>
      <Card className="grid gap-3">
        <div className="flex items-center justify-between gap-2">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Landmark className="size-5 text-leaf" aria-hidden /> Payout account
          </h2>
          <Pill tone={paid ? "mint" : "sun"}>{paid ? "Verified" : "Not set"}</Pill>
        </div>
        {paid ? (
          <Facts
            rows={[
              ["Bank", s.bankAccount.bankName ?? ""],
              ["Account", s.bankAccount.accountNumber ?? ""],
              ["Name", s.bankAccount.accountName ?? ""],
            ]}
          />
        ) : null}
        {paid ? <PayoutChange bank={s.bankAccount} /> : null}
      </Card>
      {!verified || !paid ? (
        <Link href="/vendor/onboarding" className={buttonVariants({ className: "justify-self-start" })}>
          <PencilLine data-icon="inline-start" /> Finish setup
        </Link>
      ) : null}
    </div>
  );
}

export default function SellerSettings() {
  return (
    <SellerOnly>
      <SellerSettingsContent />
    </SellerOnly>
  );
}
