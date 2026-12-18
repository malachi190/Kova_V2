import { ChevronRight } from "lucide-react";
import Link from "next/link";
import { StatusPill } from "@/components/market/bits";
import { Photo } from "@/components/market/photo";
import { naira, when, type Schemas } from "@/lib/format";

export function OrderRows({ orders, hrefBase, sub }: { orders: Schemas["OrderView"][]; hrefBase: string; sub: (o: Schemas["OrderView"]) => string }) {
  return (
    <ul className="grid gap-2">
      {orders.map((o) => (
        <li key={o.id}>
          <Link href={`${hrefBase}/${o.id}`} className="flex items-center gap-4 rounded-3xl bg-card p-3 pr-4 ring-1 ring-black/5 transition-colors hover:bg-mint/40">
            <Photo src={o.coverUrl} alt="" className="size-16 shrink-0 rounded-2xl" />
            <div className="grid min-w-0 flex-1 gap-1">
              <span className="truncate font-semibold">
                {o.quantity > 1 ? `${o.quantity} × ` : ""}
                {o.title}
              </span>
              <span className="truncate text-sm text-muted-foreground">{sub(o)}</span>
            </div>
            <div className="grid justify-items-end gap-1">
              <StatusPill status={o.status} />
              <span className="font-display text-sm font-bold">{naira(o.totalKobo)}</span>
            </div>
            <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden />
          </Link>
        </li>
      ))}
    </ul>
  );
}

export const placed = (o: Schemas["OrderView"]) => `${o.ref} · ${when(o.createdAt)}`;
