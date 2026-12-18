"use client";

import { useInfiniteQuery } from "@tanstack/react-query";
import { ChevronDown, Loader2, PackageSearch, Search } from "lucide-react";
import { useEffect, useState } from "react";
import { cn } from "cn";
import { Empty } from "@/components/market/bits";
import { OrderRows } from "@/components/market/order-list";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { api, describe } from "@/lib/api/client";
import type { OrderStatus, Schemas } from "@/lib/format";

type Order = Schemas["OrderView"];

/**
 * Admin and seller order lists: search (run by the server across every order), status tabs, and
 * "Load more" pages of 50, newest first.
 */
export function OrderBrowser({
  scope,
  tabs,
  hrefBase,
  sub,
  placeholder,
  emptyHint,
  initialQuery = "",
}: {
  scope: "admin" | "seller";
  tabs: { label: string; status: OrderStatus[] }[];
  hrefBase: string;
  sub: (o: Order) => string;
  placeholder: string;
  emptyHint: string;
  /** Start with this search, e.g. from a link (?q=). */
  initialQuery?: string;
}) {
  const [tab, setTab] = useState(0);
  const [typed, setTyped] = useState(initialQuery);
  const q = useDebounced(typed.trim(), 300);
  const status = tabs[tab].status;

  const list = useInfiniteQuery({
    queryKey: [scope, "orders", status.join(","), q],
    initialPageParam: null as string | null,
    queryFn: async ({ pageParam }) => {
      const query = { ...(status.length ? { status } : {}), ...(q ? { q } : {}), cursor: pageParam ?? undefined };
      const { data, error } =
        scope === "admin"
          ? await api.GET("/api/v1/admin/orders", { params: { query } })
          : await api.GET("/api/v1/vendor/orders", { params: { query } });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? null,
  });
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];

  return (
    <div className="grid gap-5">
      <div className="grid gap-3">
        <label className="relative flex items-center">
          <Search className="pointer-events-none absolute left-4 size-[18px] text-muted-foreground" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={(e) => setTyped(e.target.value)}
            maxLength={100}
            placeholder={placeholder}
            aria-label="Search orders"
            className="h-11 w-full rounded-full border border-input bg-card pr-4 pl-11 text-[15px] outline-none focus-visible:border-primary focus-visible:ring-4 focus-visible:ring-primary/15"
          />
          {list.isFetching && !list.isFetchingNextPage ? <Loader2 className="absolute right-4 size-4 animate-spin text-muted-foreground" aria-label="Searching" /> : null}
        </label>
        <div className="flex gap-1 overflow-x-auto">
          {tabs.map((t, i) => (
            <button
              key={t.label}
              type="button"
              onClick={() => setTab(i)}
              className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", i === tab ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
            >
              {t.label}
            </button>
          ))}
        </div>
      </div>

      {list.isPending ? (
        <PageLoading />
      ) : list.isError ? (
        <p className="text-destructive">{describe(list.error)}</p>
      ) : items.length ? (
        <>
          <OrderRows orders={items} hrefBase={hrefBase} sub={sub} />
          {list.hasNextPage ? (
            <Button variant="outline" className="justify-self-center" disabled={list.isFetchingNextPage} onClick={() => list.fetchNextPage()}>
              {list.isFetchingNextPage ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <ChevronDown data-icon="inline-start" />}
              Load more
            </Button>
          ) : null}
        </>
      ) : (
        <Empty icon={PackageSearch} title={q ? "No order matches" : "Nothing here"}>
          {q ? "Check the order number or spelling, or try another tab." : emptyHint}
        </Empty>
      )}
    </div>
  );
}

function useDebounced<T>(value: T, ms: number): T {
  const [settled, setSettled] = useState(value); // starts settled, so a linked search runs at once
  useEffect(() => {
    const t = setTimeout(() => setSettled(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return settled;
}
