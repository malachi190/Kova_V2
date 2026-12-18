import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";
import { cn } from "cn";
import { orderStatus, toneClass, type OrderStatus, type Tone } from "@/lib/format";

export function Pill({ tone = "mint", children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  return <span className={cn("inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-bold whitespace-nowrap", toneClass[tone], className)}>{children}</span>;
}

export function StatusPill({ status }: { status: OrderStatus }) {
  const s = orderStatus[status];
  return <Pill tone={s.tone}>{s.label}</Pill>;
}

export function PageTitle({ title, children, actions }: { title: string; children?: ReactNode; actions?: ReactNode }) {
  return (
    <header className="flex flex-wrap items-end justify-between gap-4">
      <div className="grid gap-1.5">
        <h1 className="text-[28px] font-bold sm:text-[34px]">{title}</h1>
        {children ? <p className="text-muted-foreground">{children}</p> : null}
      </div>
      {actions ? <div className="flex flex-wrap gap-2">{actions}</div> : null}
    </header>
  );
}

export function Card({ children, className }: { children: ReactNode; className?: string }) {
  return <section className={cn("rounded-3xl bg-card p-5 ring-1 ring-black/5 sm:p-6", className)}>{children}</section>;
}

export function Empty({ icon: Icon, title, children }: { icon: LucideIcon; title: string; children?: ReactNode }) {
  return (
    <div className="grid justify-items-center gap-3 rounded-3xl border-2 border-dashed border-border px-6 py-14 text-center">
      <span className="grid size-14 place-items-center rounded-2xl bg-mint text-forest">
        <Icon className="size-7" aria-hidden />
      </span>
      <h2 className="text-xl font-bold">{title}</h2>
      {children ? <div className="max-w-md text-muted-foreground">{children}</div> : null}
    </div>
  );
}

/** Label / value rows. */
export function Facts({ rows }: { rows: [string, ReactNode][] }) {
  return (
    <dl className="grid gap-0 divide-y divide-border">
      {rows.map(([k, v]) => (
        <div key={k} className="flex items-baseline justify-between gap-4 py-2.5">
          <dt className="text-sm text-muted-foreground">{k}</dt>
          <dd className="text-right font-semibold">{v}</dd>
        </div>
      ))}
    </dl>
  );
}

export function Stat({ label, value, icon: Icon, tone = "mint", hint }: { label: string; value: ReactNode; icon: LucideIcon; tone?: Tone; hint?: ReactNode }) {
  return (
    <div className="grid gap-3 rounded-3xl bg-card p-5 ring-1 ring-black/5">
      <span className={cn("grid size-10 place-items-center rounded-xl", toneClass[tone])}>
        <Icon className="size-5" aria-hidden />
      </span>
      <div className="grid gap-0.5">
        <span className="text-sm text-muted-foreground">{label}</span>
        <span className="font-display text-2xl font-bold">{value}</span>
        {hint ? <span className="text-xs text-muted-foreground">{hint}</span> : null}
      </div>
    </div>
  );
}
