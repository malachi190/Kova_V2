import { cn } from "cn";

/**
 * The Kova mark: a shopping cart whose basket is a padlock (shackle on top, keyhole in the middle):
 * you shop, your money stays locked until delivery. Same drawing as src/app/icon.svg (favicon).
 */
export function LogoMark({ className, tone = "forest" }: { className?: string; tone?: "forest" | "sun" }) {
  const ground = tone === "forest" ? "var(--forest)" : "var(--sun)";
  const cart = tone === "forest" ? "#ffffff" : "var(--forest)";
  const shackle = tone === "forest" ? "var(--sun)" : "var(--forest)";
  const keyhole = tone === "forest" ? "var(--forest)" : "var(--sun)";
  return (
    <svg viewBox="0 0 32 32" aria-hidden className={cn("size-8 shrink-0", className)}>
      <rect width="32" height="32" rx="9" fill={ground} />
      <path d="M13 12.5V10a4 4 0 0 1 8 0v2.5" fill="none" stroke={shackle} strokeWidth="2.4" strokeLinecap="round" />
      <path d="M4.5 8.5h2.2a1.2 1.2 0 0 1 1.15.86L8.6 12" fill="none" stroke={cart} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M8.2 12h17.6a1 1 0 0 1 .97 1.24l-1.6 6.5a2 2 0 0 1-1.94 1.52H11.4a2 2 0 0 1-1.95-1.55z" fill={cart} />
      <circle cx="17.4" cy="15.4" r="1.45" fill={keyhole} />
      <path d="M16.75 16h1.3l.35 2.6h-2z" fill={keyhole} />
      <circle cx="12.4" cy="25" r="1.9" fill={cart} />
      <circle cx="22.2" cy="25" r="1.9" fill={cart} />
    </svg>
  );
}

export function Logo({ className, tone = "forest" }: { className?: string; tone?: "forest" | "sun" }) {
  return (
    <span className={cn("inline-flex items-center gap-2", className)}>
      <LogoMark tone={tone} />
      <span className="font-display text-[22px] leading-none font-bold tracking-tight">kova</span>
    </span>
  );
}
