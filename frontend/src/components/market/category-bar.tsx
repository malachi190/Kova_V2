import { LayoutGrid } from "lucide-react";
import Link from "next/link";
import { cn } from "cn";
import { CategoryIcon } from "@/components/market/category-icon";
import type { Category } from "@/lib/categories";

const chip = "flex shrink-0 items-center gap-2 rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap transition-colors";

/**
 * Scrolling rows of category chips. With a category open, a second row lists its subcategories.
 * `href(slug)` builds the link (keeping other filters); no slug = all categories.
 */
export function CategoryBar({ tree, active, href }: { tree: Category[]; active?: string; href: (slug?: string) => string }) {
  const open = tree.find((c) => c.slug === active || c.subcategories.some((s) => s.slug === active));
  return (
    <div className="grid gap-2">
      <nav aria-label="Categories" className="-mx-4 overflow-x-auto px-4 pb-1 [scrollbar-width:none] sm:-mx-6 sm:px-6">
        <ul className="flex gap-2">
          <li>
            <Link href={href()} className={cn(chip, !open ? "bg-forest text-white" : "bg-card ring-1 ring-black/5 hover:bg-mint")}>
              <LayoutGrid className="size-4" aria-hidden /> All
            </Link>
          </li>
          {tree.map((c) => (
              <li key={c.slug}>
                <Link
                  href={href(c.slug)}
                  aria-current={open?.slug === c.slug ? "true" : undefined}
                  className={cn(chip, open?.slug === c.slug ? "bg-forest text-white" : "bg-card ring-1 ring-black/5 hover:bg-mint")}
                >
                  <CategoryIcon icon={c.icon} className="size-4" /> {c.name}
                </Link>
              </li>
          ))}
        </ul>
      </nav>
      {open && open.subcategories.length ? (
        <nav aria-label={`${open.name}: subcategories`} className="-mx-4 overflow-x-auto px-4 pb-1 [scrollbar-width:none] sm:-mx-6 sm:px-6">
          <ul className="flex gap-2">
            <li>
              <Link href={href(open.slug)} className={cn(chip, "py-1.5", active === open.slug ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}>
                All {open.name.toLowerCase()}
              </Link>
            </li>
            {open.subcategories.map((s) => (
              <li key={s.slug}>
                <Link
                  href={href(s.slug)}
                  aria-current={active === s.slug ? "true" : undefined}
                  className={cn(chip, "py-1.5", active === s.slug ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
                >
                  {s.name}
                  <span className="text-xs font-normal opacity-70">{s.liveListings.toLocaleString()}</span>
                </Link>
              </li>
            ))}
          </ul>
        </nav>
      ) : null}
    </div>
  );
}
