import { cn } from "cn";

/** The Kova mark: a padlock that is also a shopping bag (money locked while you shop). */
export function LogoMark({ className, tone = "forest" }: { className?: string; tone?: "forest" | "sun" }) {
  const ground = tone === "forest" ? "var(--forest)" : "var(--sun)";
  const body = tone === "forest" ? "#ffffff" : "var(--forest)";
  const shackle = tone === "forest" ? "var(--sun)" : "var(--forest)";
  return (
    <svg viewBox="0 0 32 32" aria-hidden className={cn("size-8 shrink-0", className)}>
      <rect width="32" height="32" rx="9" fill={ground} />
      <path d="M11 14.5V11a5 5 0 0 1 10 0v3.5" fill="none" stroke={shackle} strokeWidth="2.8" strokeLinecap="round" />
      <rect x="7.5" y="13" width="17" height="12.5" rx="4" fill={body} />
      <rect x="14.6" y="17" width="2.8" height="5" rx="1.4" fill={ground} />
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
