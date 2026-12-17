import { ArrowRight, BadgeCheck, Banknote, ShieldCheck, ShoppingBag, Store, WifiOff } from "lucide-react";
import Link from "next/link";
import { Suspense } from "react";
import { EscrowScene } from "@/components/brand/escrow-scene";
import { Empty } from "@/components/market/bits";
import { ListingFeed } from "@/components/market/listing-feed";
import { ListingGridSkeleton } from "@/components/market/listing-card";
import { buttonVariants } from "@/components/ui/button";
import { latestListings } from "@/lib/server/public-api";

const steps = [
  { title: "Find it on Kova", body: "Browse listings from sellers who verified their identity before they could sell." },
  { title: "Pay, and Kova holds it", body: "The seller can see the money is there, but can't touch it yet." },
  { title: "Confirm delivery. The seller gets paid.", body: "The money moves when your order arrives. Something wrong? Open a dispute and it stays put." },
];

const sellerPoints = [
  { icon: Store, title: "Your own store", body: "One page for everything you sell, where buyers across Nigeria can find it." },
  { icon: BadgeCheck, title: "A verified badge", body: "Verify your identity once. Buyers see you're real before they pay." },
  { icon: Banknote, title: "Paid to your bank", body: "When the buyer confirms delivery, the money goes to your verified account." },
];

export default function Home() {
  return (
    <>
      <section className="relative overflow-hidden bg-forest text-white">
        <div aria-hidden className="pointer-events-none absolute -top-40 -left-40 size-[28rem] rounded-full bg-leaf/50 blur-3xl" />
        <div className="relative mx-auto grid max-w-6xl items-center gap-10 px-4 pt-10 pb-14 sm:px-6 lg:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)] lg:py-16">
          <div className="grid gap-6">
            <h1 className="animate-rise text-[44px] font-bold sm:text-[60px]">Shop from verified sellers.</h1>
            <p className="max-w-xl animate-rise text-lg text-white/80 [animation-delay:120ms]">
              <span className="block font-semibold text-white">Your money waits until your order arrives.</span>
              Kova is a marketplace with the safety built in. We hold your payment and release it to the seller only when
              you confirm delivery.
            </p>
            <div className="flex animate-rise flex-wrap gap-3 [animation-delay:240ms]">
              <Link href="#latest" className={buttonVariants({ variant: "sun", size: "lg", className: "max-sm:w-full" })}>
                <ShoppingBag data-icon="inline-start" className="size-5" />
                Start shopping
              </Link>
              <Link
                href="/vendor/signup"
                className={buttonVariants({ variant: "outline", size: "lg", className: "border-white/30 bg-transparent max-sm:w-full text-white hover:bg-white/10 hover:text-white" })}
              >
                <Store data-icon="inline-start" className="size-5" />
                Sell on Kova
              </Link>
            </div>
          </div>
          <EscrowScene className="pb-6 max-lg:hidden" />
        </div>
      </section>


      <section id="latest" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-14 sm:px-6">
        <div className="mb-8 flex flex-wrap items-end justify-between gap-3">
          <div className="grid gap-1.5">
            <h2 className="text-[28px] font-bold sm:text-[36px]">Just listed</h2>
            <p className="flex items-center gap-1.5 text-muted-foreground">
              <ShieldCheck className="size-4 text-leaf" aria-hidden />
              Every seller verified their identity. Every payment is held until delivery.
            </p>
          </div>
        </div>
        <Suspense fallback={<ListingGridSkeleton />}>
          <Latest />
        </Suspense>
      </section>

      <section className="mx-auto max-w-6xl px-4 pt-6 pb-20 sm:px-6">
        <h2 className="max-w-xl text-[32px] font-bold sm:text-[40px]">How it works</h2>
        <ol className="mt-10 grid gap-4 md:grid-cols-3">
          {steps.map((s, i) => (
            <li key={s.title} className="grid content-start gap-3 rounded-3xl bg-card p-6 ring-1 ring-black/5">
              <span className="grid size-11 place-items-center rounded-full bg-mint font-display text-lg font-bold text-forest">{i + 1}</span>
              <h3 className="text-xl font-bold">{s.title}</h3>
              <p className="text-muted-foreground">{s.body}</p>
            </li>
          ))}
        </ol>
      </section>

      <section className="bg-sun text-forest">
        <div className="mx-auto grid max-w-6xl gap-10 px-4 py-20 sm:px-6 lg:grid-cols-[minmax(0,0.9fr)_minmax(0,1.1fr)]">
          <div className="grid content-start gap-5">
            <h2 className="text-[32px] font-bold sm:text-[40px]">Open a store on Kova.</h2>
            <p className="text-lg text-forest/80">
              Reach buyers who are ready to pay, because they know their money is safe. You focus on orders, we handle the trust.
            </p>
            <Link href="/vendor/signup" className={buttonVariants({ size: "lg", className: "justify-self-start bg-forest hover:bg-forest-soft" })}>
              Open your store
              <ArrowRight data-icon="inline-end" className="size-5" />
            </Link>
          </div>
          <ul className="grid gap-3">
            {sellerPoints.map((p) => (
              <li key={p.title} className="flex gap-4 rounded-3xl bg-white/60 p-5">
                <span className="grid size-12 shrink-0 place-items-center rounded-2xl bg-forest text-sun">
                  <p.icon className="size-6" />
                </span>
                <div className="grid gap-1">
                  <h3 className="text-lg font-bold">{p.title}</h3>
                  <p className="text-forest/75">{p.body}</p>
                </div>
              </li>
            ))}
          </ul>
        </div>
      </section>
    </>
  );
}

async function Latest() {
  const first = await latestListings();
  if (!first) {
    return (
      <Empty icon={WifiOff} title="Listings didn't load">
        We couldn&apos;t reach Kova just now. Refresh the page in a moment.
      </Empty>
    );
  }
  return <ListingFeed first={first} />;
}
