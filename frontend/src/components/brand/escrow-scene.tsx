import { LockKeyhole } from "lucide-react";
import { cn } from "cn";

/**
 * The picture of what Kova does: a chat with a vendor, a Kova pay link, and the money held.
 * Sample conversation, not real users. Bubbles appear in sequence once (the page's one moment of motion).
 */
export function EscrowScene({ className, animate = true }: { className?: string; animate?: boolean }) {
  const step = (i: number) =>
    animate ? { className: "animate-rise", style: { animationDelay: `${300 + i * 450}ms` } } : { className: "", style: {} };
  return (
    <div className={cn("relative mx-auto mb-10 w-full max-w-[340px]", className)} aria-label="Example: paying a vendor through Kova">
      <div className="rounded-[2.2rem] border-[6px] border-[#0a2c21] bg-[#f3f6f1] p-3 text-foreground shadow-[0_30px_60px_-20px_rgb(0_0_0/0.45)]">
        <div className="flex items-center gap-2.5 border-b border-black/5 px-1 pb-3">
          <span className="grid size-9 place-items-center rounded-full bg-[#f4c7d6] font-display text-xs font-bold text-[#7a1f43]">AT</span>
          <div className="leading-tight">
            <p className="text-sm font-semibold">amaka.thrifts</p>
            <p className="text-xs text-muted-foreground">Usually replies in minutes</p>
          </div>
        </div>
        <div className="grid gap-2 px-1 pt-3 pb-1 text-[13.5px] leading-snug">
          <p {...step(0)} className={cn("max-w-[80%] justify-self-end rounded-2xl rounded-br-md bg-leaf px-3 py-2 text-white", step(0).className)}>
            Is the green bomber still available?
          </p>
          <p {...step(1)} className={cn("max-w-[80%] rounded-2xl rounded-bl-md bg-white px-3 py-2 shadow-sm", step(1).className)}>
            Yes! Size M. Pay with my Kova link and I&apos;ll ship today
          </p>
          <div {...step(2)} className={cn("w-[88%] overflow-hidden rounded-2xl bg-white shadow-sm", step(2).className)}>
            <div className="h-20 bg-[linear-gradient(135deg,#2f6b4a,#7fb98f)]" />
            <div className="grid gap-2 p-3">
              <div className="flex items-baseline justify-between gap-2">
                <p className="font-semibold">Vintage bomber jacket</p>
                <p className="font-display text-sm font-bold">₦18,500</p>
              </div>
              <span className="inline-flex h-9 items-center justify-center gap-1.5 rounded-full bg-forest text-[13px] font-semibold text-white">
                <LockKeyhole className="size-3.5" /> Pay safely with Kova
              </span>
            </div>
          </div>
        </div>
      </div>
      <div
        className={cn(
          "absolute -right-3 -bottom-14 flex max-w-[230px] items-center gap-3 rounded-2xl bg-sun p-3 pr-4 text-forest shadow-[0_16px_30px_-12px_rgb(0_0_0/0.5)] sm:-right-10",
          animate && "animate-drop",
        )}
        style={animate ? { animationDelay: "1900ms" } : undefined}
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
