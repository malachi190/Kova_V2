import Link from "next/link";
import type { ReactNode } from "react";
import { EscrowScene } from "@/components/brand/escrow-scene";
import { Logo } from "@/components/brand/logo";

/** Sign-in and sign-up: the picture on the left (desktop), the form on the right. */
export default function AuthLayout({ children }: { children: ReactNode }) {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
      <aside className="relative hidden overflow-hidden bg-forest px-12 py-10 text-white lg:flex lg:flex-col">
        <Link href="/" aria-label="Kova home">
          <Logo tone="sun" />
        </Link>
        <div className="grid flex-1 place-items-center py-10">
          <EscrowScene animate={false} />
        </div>
        <p className="max-w-sm text-lg text-white/80">Kova holds the payment until the buyer confirms the order arrived.</p>
        <div aria-hidden className="pointer-events-none absolute -top-32 -right-32 size-96 rounded-full bg-leaf/40 blur-3xl" />
      </aside>
      <main className="flex flex-col px-5 py-6 sm:px-10">
        <Link href="/" aria-label="Kova home" className="lg:hidden">
          <Logo />
        </Link>
        <div className="mx-auto grid w-full max-w-[420px] flex-1 content-center py-10">{children}</div>
      </main>
    </div>
  );
}
