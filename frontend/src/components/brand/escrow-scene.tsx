import { BadgeCheck, LockKeyhole, Search, Truck } from "lucide-react";
import { cn } from "cn";

/**
 * The picture of what Kova does: a listing from a verified seller on Kova, the "Buy safely" button,
 * and the money held until delivery. Sample listing, not real data. Parts appear in turn once
 * (the page's one moment of motion), then the badge drops in.
 */
export function EscrowScene({ className, animate = true }: { className?: string; animate?: boolean }) {
  const rise = (i: number) =>
    animate ? { className: "animate-rise", style: { animationDelay: `${250 + i * 220}ms` } } : { className: "", style: undefined };
  return (
    <div className={cn("relative mx-auto mb-10 w-full max-w-[340px]", className)} aria-label="Example: buying a listing on Kova">
      <div className="rounded-[2.2rem] border-[6px] border-[#0a2c21] bg-[#f3f6f1] p-3 text-foreground shadow-[0_30px_60px_-20px_rgb(0_0_0/0.45)]">
        <div style={rise(0).style} className={cn("flex h-10 items-center gap-2 rounded-full bg-white px-4 text-[13px] text-muted-foreground shadow-sm", rise(0).className)}>
          <Search className="size-4" /> Search Kova
        </div>
        <div style={rise(1).style} className={cn("mt-3 overflow-hidden rounded-2xl bg-white shadow-sm", rise(1).className)}>
          <div className="relative h-36 bg-[linear-gradient(135deg,#2f6b4a,#7fb98f)]">
            <span className="absolute top-3 left-3 rounded-full bg-white/90 px-2.5 py-1 text-[11px] font-semibold text-forest">Fashion</span>
          </div>
          <div className="grid gap-3 p-4">
            <div className="flex items-baseline justify-between gap-2">
              <p className="font-semibold">Vintage bomber jacket</p>
              <p className="font-display text-[15px] font-bold">₦18,500</p>
            </div>
            <div style={rise(2).style} className={cn("flex items-center gap-2.5", rise(2).className)}>
              <span className="grid size-8 place-items-center rounded-full bg-[#f4c7d6] font-display text-[10px] font-bold text-[#7a1f43]">AT</span>
              <div className="leading-tight">
                <p className="text-[13px] font-semibold">Amaka Thrifts</p>
                <p className="flex items-center gap-1 text-[12px] text-leaf">
                  <BadgeCheck className="size-3.5" /> Verified seller
                </p>
              </div>
            </div>
            <p style={rise(3).style} className={cn("flex items-center gap-1.5 text-[12px] text-muted-foreground", rise(3).className)}>
              <Truck className="size-3.5" /> Delivery in 2–3 days
            </p>
            <span
              style={rise(4).style}
              className={cn("inline-flex h-10 items-center justify-center gap-1.5 rounded-full bg-forest text-[13px] font-semibold text-white", rise(4).className)}
            >
              <LockKeyhole className="size-3.5" /> Buy safely
            </span>
          </div>
        </div>
      </div>
      <div
        className={cn(
          "absolute -right-3 -bottom-14 flex max-w-[230px] items-center gap-3 rounded-2xl bg-sun p-3 pr-4 text-forest shadow-[0_16px_30px_-12px_rgb(0_0_0/0.5)] sm:-right-10",
          animate && "animate-drop",
        )}
        style={animate ? { animationDelay: "1500ms" } : undefined}
      >
        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-forest text-sun">
          <LockKeyhole className="size-5" />
        </span>
        <p className="text-[13px] leading-tight">
          <span className="block font-display text-[15px] font-bold">₦18,500 held</span>
          Released when you confirm delivery
        </p>
      </div>
    </div>
  );
}
