"use client";

import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, ArrowRight, Banknote, Clock, Hourglass, PackageCheck, Plus, Truck, Wallet } from "lucide-react";
import Link from "next/link";
import { Card, Facts, PageTitle, Stat } from "@/components/market/bits";
import { OrderRows, placed } from "@/components/market/order-list";
import { PageLoading } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { api } from "@/lib/api/client";
import { useVendorProfile } from "@/lib/api/queries";
import { TrustedBadge } from "@/components/market/stars";
import { useSellerTrust } from "@/lib/api/reviews";
import { useSellerSummary, useWallet } from "@/lib/api/seller";
import { naira, type Schemas } from "@/lib/format";
import { SellerOnly } from "@/components/gates";

function SellerOverviewContent() {
  const store = useVendorProfile(true);
  const wallet = useWallet();
  const summary = useSellerSummary();
  const trust = useSellerTrust(!!store.data);
  const toShip = useQuery({
    queryKey: ["seller", "orders", "to-ship"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/orders", { params: { query: { status: ["SHIP_OVERDUE", "PAID"] } } });
      if (error) throw error;
      return data.items;
    },
  });

  if (store.isLoading || wallet.isLoading || summary.isLoading) return <PageLoading />;
  const s = store.data;
  const ready = !!s && s.kyc.status === "VERIFIED" && s.bankAccount.status === "VERIFIED";
  const sum = summary.data;
  const w = wallet.data;

  return (
    <div className="grid animate-rise gap-6">
      <PageTitle
        title={s?.storeName ?? "Your store"}
        actions={
          <Link href="/seller/listings/new" className={buttonVariants()}>
            <Plus data-icon="inline-start" /> Add a listing
          </Link>
        }
      >
        {s?.tier === "NEW" ? "New seller: order limits lift after 5 completed orders." : "Here's how your store is doing."}
      </PageTitle>

      {!ready ? (
        <Link href="/vendor/onboarding" className="group flex items-center gap-4 rounded-3xl bg-sun p-5 text-forest">
          <AlertTriangle className="size-6 shrink-0" aria-hidden />
          <span className="flex-1">
            <span className="block font-bold">Finish setting up to start selling</span>
            <span className="text-forest/80">Verify your identity and add a payout account. Buyers can&apos;t see your listings until then.</span>
          </span>
          <ArrowRight className="size-5 transition-transform group-hover:translate-x-1" aria-hidden />
        </Link>
      ) : null}

      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <Stat icon={Wallet} label="Available" value={naira(w?.availableKobo ?? 0)} tone="forest" hint="Ready to withdraw" />
        <Stat icon={Hourglass} label="Held by Kova" value={naira(w?.pendingKobo ?? 0)} tone="sun" hint="Released on delivery" />
        <Stat icon={Truck} label="To ship" value={(sum?.toShip ?? 0) + (sum?.overdue ?? 0)} tone={sum?.overdue ? "danger" : "mint"} hint={sum?.overdue ? `${sum.overdue} late` : "Paid orders"} />
        <Stat icon={PackageCheck} label="Sales, 30 days" value={naira(sum?.salesLast30DaysKobo ?? 0)} hint={`${sum?.completed ?? 0} completed in total`} />
      </div>

      <Card className="grid gap-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Clock className="size-5 text-leaf" aria-hidden /> Ship next
          </h2>
          <Link href="/seller/orders" className={buttonVariants({ variant: "ghost", size: "sm" })}>
            All orders <ArrowRight data-icon="inline-end" />
          </Link>
        </div>
        {toShip.data?.length ? (
          <OrderRows orders={toShip.data.slice(0, 5)} hrefBase="/seller/orders" sub={placed} />
        ) : (
          <p className="text-muted-foreground">Nothing waiting to ship. New paid orders show up here.</p>
        )}
      </Card>

      {trust.data && s ? <TrustCard trust={trust.data} storeId={s.id} /> : null}

      <div className="grid gap-3 sm:grid-cols-2">
        <Link href="/seller/wallet" className="flex items-center gap-4 rounded-3xl bg-forest p-5 text-white transition-transform hover:-translate-y-0.5">
          <span className="grid size-11 place-items-center rounded-2xl bg-sun text-forest">
            <Banknote className="size-5" aria-hidden />
          </span>
          <span className="flex-1">
            <span className="block font-bold">Withdraw to your bank</span>
            <span className="text-sm text-white/75">{s?.bankAccount.bankName ? `${s.bankAccount.bankName} ${s.bankAccount.accountNumber}` : "Add a payout account first"}</span>
          </span>
        </Link>
        {sum?.disputed ? (
          <Link href="/seller/disputes" className="flex items-center gap-4 rounded-3xl bg-destructive/10 p-5 text-destructive">
            <AlertTriangle className="size-6" aria-hidden />
            <span className="font-bold">
              {sum.disputed} {sum.disputed === 1 ? "dispute needs" : "disputes need"} your response
            </span>
          </Link>
        ) : null}
      </div>
    </div>
  );
}

/** The seller's own score and what it is made of. Buyers see the badge and the reviews, never the number. */
function TrustCard({ trust: t, storeId }: { trust: Schemas["SellerTrust"]; storeId: string }) {
  return (
    <Card className="grid gap-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="flex flex-wrap items-center gap-3 text-lg font-bold">Your reputation {t.trusted ? <TrustedBadge /> : null}</h2>
        <Link href={`/stores/${storeId}#reviews`} className={buttonVariants({ variant: "ghost", size: "sm" })}>
          See your store <ArrowRight data-icon="inline-end" />
        </Link>
      </div>
      <div className="grid gap-x-8 gap-y-4 sm:grid-cols-[160px_minmax(0,1fr)]">
        <div className="grid content-start gap-1">
          <span className="font-display text-4xl font-bold">
            {t.score ?? "–"}
            <span className="text-lg text-muted-foreground">/100</span>
          </span>
          <span className="text-sm text-muted-foreground">{t.score == null ? `Your score starts after 5 completed orders (${t.completed} so far).` : "Only you and Kova see this score."}</span>
        </div>
        <Facts
          rows={[
            ["Rating", t.rating == null ? "No reviews yet" : `${t.rating.toFixed(1)} from ${t.reviews} ${t.reviews === 1 ? "review" : "reviews"}`],
            ["Shipped on time", `${t.onTimePercent}%`],
            ["Disputes lost", t.disputesLost],
          ]}
        />
      </div>
      {t.trusted ? null : (
        <p className="text-sm text-muted-foreground">
          Earn the Trusted seller badge with 10 completed orders, 3 reviews averaging 4 stars or more, 90% shipped on time, few lost disputes and a score of 80. Based on the last 12 months.
        </p>
      )}
    </Card>
  );
}

export default function SellerOverview() {
  return (
    <SellerOnly>
      <SellerOverviewContent />
    </SellerOnly>
  );
}
