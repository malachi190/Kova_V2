"use client";

import { Search } from "lucide-react";
import { useRouter } from "next/navigation";
import { cn } from "cn";

/** The marketplace search box. Big in the home hero, compact in the header. Goes to /search?q=. */
export function SearchBar({ size = "header", defaultValue, autoFocus }: { size?: "hero" | "header"; defaultValue?: string; autoFocus?: boolean }) {
  const router = useRouter();
  const hero = size === "hero";
  return (
    <form
      role="search"
      onSubmit={(e) => {
        e.preventDefault();
        const q = String(new FormData(e.currentTarget).get("q") ?? "").trim();
        router.push(q ? `/search?q=${encodeURIComponent(q)}` : "/search");
      }}
      className={cn("relative flex w-full items-center", hero ? "max-w-3xl" : "max-w-xl")}
    >
      <Search aria-hidden className={cn("pointer-events-none absolute text-muted-foreground", hero ? "left-6 size-6" : "left-4 size-[18px]")} />
      <input
        name="q"
        type="search"
        defaultValue={defaultValue}
        autoFocus={autoFocus}
        maxLength={100}
        aria-label="Search Kova"
        placeholder={hero ? "What are you looking for? Try “iPhone 13” or “sofa”" : "Search Kova"}
        className={cn(
          "w-full rounded-full bg-card text-foreground outline-none placeholder:text-muted-foreground focus-visible:ring-4",
          hero
            ? "h-16 pr-36 pl-15 text-lg shadow-[0_18px_50px_-20px_rgba(0,0,0,0.5)] focus-visible:ring-sun/60 sm:h-[4.5rem]"
            : "h-11 border border-input pr-4 pl-11 text-[15px] focus-visible:border-primary focus-visible:ring-primary/15",
        )}
      />
      {hero ? (
        <button
          type="submit"
          className="absolute right-2 inline-flex h-12 items-center gap-2 rounded-full bg-sun px-6 font-semibold text-forest transition-colors hover:bg-[#ffdc66] sm:h-14"
        >
          <Search className="size-5" aria-hidden />
          <span className="max-sm:sr-only">Search</span>
        </button>
      ) : null}
    </form>
  );
}
