import { Star } from "lucide-react";
import { cn } from "cn";
import { Pill } from "@/components/market/bits";
import { ShieldStar } from "@/components/market/shield-star";

/** ★★★★☆ Read out as "4 out of 5 stars". */
export function Stars({ value, className }: { value: number; className?: string }) {
  return (
    <span role="img" aria-label={`${value} out of 5 stars`} className={cn("inline-flex gap-0.5", className)}>
      {[1, 2, 3, 4, 5].map((n) => (
        <Star key={n} aria-hidden className={cn("size-4", n <= Math.round(value) ? "fill-sun text-amber-500" : "text-border")} />
      ))}
    </span>
  );
}

/** "4.8 (12)": short rating for a line of facts. */
export function Rating({ rating, reviews, className }: { rating: number; reviews: number; className?: string }) {
  return (
    <span className={cn("inline-flex items-center gap-1", className)}>
      <Star aria-hidden className="size-4 fill-sun text-amber-500" />
      <span className="font-semibold">{rating.toFixed(1)}</span>
      <span>
        ({reviews.toLocaleString()} {reviews === 1 ? "review" : "reviews"})
      </span>
    </span>
  );
}

/** Kova's badge for a strong track record. Not the same as "verified", which only means we know who they are. */
export function TrustedBadge() {
  return (
    <Pill tone="sun" className="bg-sun">
      <ShieldStar className="size-3.5" /> Trusted seller
    </Pill>
  );
}
