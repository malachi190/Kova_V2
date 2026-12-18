import { LayoutGrid } from "lucide-react";
import Link from "next/link";
import { cn } from "cn";
import { CATEGORIES } from "@/lib/categories";

/** A scrolling row of category chips. `active` highlights the current one; `base` keeps other filters. */
export function CategoryBar({ active, href }: { active?: string; href: (code?: string) => string }) {
  const chip = "flex shrink-0 items-center gap-2 rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap transition-colors";
  return (
    <nav aria-label="Categories" className="-mx-4 overflow-x-auto px-4 pb-1 [scrollbar-width:none] sm:-mx-6 sm:px-6">
      <ul className="flex gap-2">
        <li>
          <Link href={href()} className={cn(chip, !active ? "bg-forest text-white" : "bg-card ring-1 ring-black/5 hover:bg-mint")}>
            <LayoutGrid className="size-4" aria-hidden /> All
          </Link>
        </li>
        {CATEGORIES.map((c) => (
          <li key={c.code}>
            <Link href={href(c.code)} className={cn(chip, active === c.code ? "bg-forest text-white" : "bg-card ring-1 ring-black/5 hover:bg-mint")}>
              <c.icon className="size-4" aria-hidden /> {c.label}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}
