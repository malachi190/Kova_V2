import { Loader2 } from "lucide-react";
import type { Metadata } from "next";
import { Suspense } from "react";
import { Logo } from "@/components/brand/logo";
import { RiderDelivery } from "@/components/market/delivery";

/** The rider link (SYSTEM.md §9.4): no sign-in, no site menus, works on any phone. Not for search engines. */
export const metadata: Metadata = { title: "Kova delivery", robots: { index: false, follow: false } };

export default function DeliverPage({ params }: PageProps<"/deliver/[token]">) {
  return (
    <main className="mx-auto grid w-full max-w-md gap-6 px-4 py-8">
      <Logo />
      <Suspense fallback={<Loader2 className="mx-auto size-6 animate-spin text-muted-foreground" aria-label="Loading" />}>
        <Rider params={params} />
      </Suspense>
      <p className="text-center text-xs text-muted-foreground">Kova holds the buyer&apos;s payment until delivery is confirmed.</p>
    </main>
  );
}

/** Reads the token from the URL, so it sits inside Suspense (the rest of the page renders at once). */
async function Rider({ params }: Pick<PageProps<"/deliver/[token]">, "params">) {
  const { token } = await params;
  return <RiderDelivery token={token} />;
}
