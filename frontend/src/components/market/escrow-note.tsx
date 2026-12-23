import { ShieldCheck } from "lucide-react";

/** The promise next to every pay button. */
export function EscrowNote({ who }: { who: string }) {
  return (
    <div className="flex gap-3 rounded-3xl bg-forest p-5 text-white">
      <ShieldCheck className="size-6 shrink-0 text-sun" aria-hidden />
      <p className="text-sm text-white/85">
        Kova holds your payment. {who} gets it only after your order is delivered and you&apos;ve had 24 hours to check it.
      </p>
    </div>
  );
}
