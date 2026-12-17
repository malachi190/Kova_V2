"use client";

import { ArrowUpDown, Check, SlidersHorizontal, X } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/textarea";
import { NIGERIAN_STATES, conditionLabel, naira } from "@/lib/format";

type Params = Record<string, string | undefined>;

const sorts = [
  ["RELEVANCE", "Best match"],
  ["NEWEST", "Newest"],
  ["PRICE_LOW", "Price: low to high"],
  ["PRICE_HIGH", "Price: high to low"],
] as const;

/** Sort, condition, location and price. Each change updates the URL, so results can be shared. */
export function Filters({ params: p }: { params: Params }) {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const go = (change: Params) => {
    const next: Params = { ...p, page: undefined, ...change };
    const qs = new URLSearchParams(Object.entries(next).filter((e): e is [string, string] => !!e[1]));
    router.push(`/search?${qs}`);
  };
  const active = [
    p.condition ? { key: "condition", label: conditionLabel[p.condition as keyof typeof conditionLabel] } : null,
    p.state ? { key: "state", label: p.state } : null,
    p.minPriceKobo || p.maxPriceKobo
      ? {
          key: "price",
          label: `${p.minPriceKobo ? naira(Number(p.minPriceKobo)) : "₦0"} – ${p.maxPriceKobo ? naira(Number(p.maxPriceKobo)) : "any"}`,
        }
      : null,
  ].filter((x): x is { key: string; label: string } => x !== null);
  const select = "h-10 w-auto rounded-full pr-9 pl-4 text-sm font-semibold";

  return (
    <div className="grid gap-3">
      <div className="flex flex-wrap items-center gap-2">
        <label className="flex items-center gap-1.5">
          <ArrowUpDown className="size-4 text-muted-foreground" aria-hidden />
          <span className="sr-only">Sort</span>
          <Select className={select} value={p.sort ?? (p.q ? "RELEVANCE" : "NEWEST")} onChange={(e) => go({ sort: e.target.value })}>
            {sorts.filter(([v]) => v !== "RELEVANCE" || p.q).map(([v, l]) => (
              <option key={v} value={v}>
                {l}
              </option>
            ))}
          </Select>
        </label>
        <Select className={select} aria-label="Condition" value={p.condition ?? ""} onChange={(e) => go({ condition: e.target.value || undefined })}>
          <option value="">Any condition</option>
          {Object.entries(conditionLabel).map(([k, v]) => (
            <option key={k} value={k}>
              {v}
            </option>
          ))}
        </Select>
        <Select className={select} aria-label="Location" value={p.state ?? ""} onChange={(e) => go({ state: e.target.value || undefined })}>
          <option value="">All Nigeria</option>
          {NIGERIAN_STATES.map((s) => (
            <option key={s}>{s}</option>
          ))}
        </Select>
        <Button variant="outline" size="sm" aria-expanded={open} onClick={() => setOpen((o) => !o)}>
          <SlidersHorizontal data-icon="inline-start" /> Price
        </Button>
        {active.map((a) => (
          <button
            key={a.key}
            type="button"
            onClick={() => go(a.key === "price" ? { minPriceKobo: undefined, maxPriceKobo: undefined } : { [a.key]: undefined })}
            className="flex items-center gap-1 rounded-full bg-mint px-3 py-1.5 text-sm font-semibold text-forest hover:bg-mint/70"
          >
            {a.label} <X className="size-3.5" aria-label="Remove" />
          </button>
        ))}
      </div>
      {open ? (
        <form
          className="flex animate-rise flex-wrap items-end gap-2 rounded-2xl bg-card p-3 ring-1 ring-black/5"
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            const kobo = (v: FormDataEntryValue | null) => {
              const n = Number(String(v ?? "").replace(/,/g, ""));
              return n > 0 ? String(Math.round(n * 100)) : undefined;
            };
            setOpen(false);
            go({ minPriceKobo: kobo(f.get("min")), maxPriceKobo: kobo(f.get("max")) });
          }}
        >
          <PriceInput name="min" label="Min ₦" defaultKobo={p.minPriceKobo} />
          <PriceInput name="max" label="Max ₦" defaultKobo={p.maxPriceKobo} />
          <Button type="submit" size="sm">
            <Check data-icon="inline-start" /> Apply
          </Button>
        </form>
      ) : null}
    </div>
  );
}

function PriceInput({ name, label, defaultKobo }: { name: string; label: string; defaultKobo?: string }) {
  return (
    <label className="grid gap-1 text-xs font-semibold text-muted-foreground">
      {label}
      <input
        name={name}
        inputMode="numeric"
        defaultValue={defaultKobo ? String(Number(defaultKobo) / 100) : ""}
        className="h-10 w-32 rounded-full border border-input bg-background px-4 text-sm text-foreground outline-none focus-visible:border-primary"
      />
    </label>
  );
}
