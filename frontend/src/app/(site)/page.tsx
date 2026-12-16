import { BadgeCheck, Banknote, ShieldCheck } from "lucide-react";
import Link from "next/link";
import { EscrowScene } from "@/components/brand/escrow-scene";
import { buttonVariants } from "@/components/ui/button";

const steps = [
  { title: "The vendor sends you a Kova link", body: "One link with the item, the price and the delivery fee. No account numbers in the DMs." },
  { title: "You pay. Kova holds it.", body: "The vendor can see the money is there, but can't touch it yet." },
  { title: "It arrives. The vendor gets paid.", body: "Confirm delivery and the money moves. Something wrong? Open a dispute and it stays put." },
];

const sellerPoints = [
  { icon: BadgeCheck, title: "A verified badge", body: "Verify your identity once. Buyers see you're real before they pay." },
  { icon: ShieldCheck, title: "Fewer “is this legit?” chats", body: "First-time buyers say yes faster when their money is protected." },
  { icon: Banknote, title: "Paid to your bank", body: "When the buyer confirms, the money goes to your verified account." },
];

export default function Home() {
  return (
    <>
      <section className="relative overflow-hidden bg-forest text-white">
        <div aria-hidden className="pointer-events-none absolute -top-40 -left-40 size-[28rem] rounded-full bg-leaf/50 blur-3xl" />
        <div className="relative mx-auto grid max-w-6xl items-center gap-14 px-4 pt-14 pb-20 sm:px-6 lg:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)] lg:py-24">
          <div className="grid gap-6">
            <h1 className="animate-rise text-[40px] font-bold sm:text-[52px]">Your money waits until your order arrives.</h1>
            <p className="max-w-xl animate-rise text-lg text-white/80 [animation-delay:120ms]">
              Buying from a vendor on Instagram, WhatsApp or TikTok? Pay through Kova. We hold the money and release it
              to the vendor only when you confirm your order came.
            </p>
            <div className="flex animate-rise flex-wrap gap-3 [animation-delay:240ms]">
              <Link href="/login" className={buttonVariants({ variant: "sun", size: "lg" })}>
                Start shopping
              </Link>
              <Link
                href="/vendor/signup"
                className={buttonVariants({ variant: "outline", size: "lg", className: "border-white/30 bg-transparent text-white hover:bg-white/10 hover:text-white" })}
              >
                Sell on Kova
              </Link>
            </div>
          </div>
          <EscrowScene className="pb-6" />
        </div>
      </section>

      <section className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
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
            <h2 className="text-[32px] font-bold sm:text-[40px]">Sell to people who&apos;ve never met you.</h2>
            <p className="text-lg text-forest/80">
              Trust is the hardest part of selling online. Kova carries it for you, so you can spend your time on orders.
            </p>
            <Link href="/vendor/signup" className={buttonVariants({ size: "lg", className: "justify-self-start bg-forest hover:bg-forest-soft" })}>
              Open your store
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
