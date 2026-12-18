"use client";

import { useInfiniteQuery } from "@tanstack/react-query";
import { ChevronDown, Loader2 } from "lucide-react";
import { ListingCard } from "@/components/market/listing-card";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/api/client";
import type { operations } from "@/lib/api/schema";
import type { Schemas } from "@/lib/format";

/** The search filters, as the API takes them (without the cursor, which this component manages). */
export type SearchQuery = Omit<NonNullable<operations["search"]["parameters"]["query"]>, "cursor">;

/**
 * Search and category results. The first page is rendered on the server; "Load more" continues from
 * the cursor, with no limit on how far.
 */
export function SearchResults({ first, query }: { first: Schemas["SearchPage"]; query: SearchQuery }) {
  const results = useInfiniteQuery({
    queryKey: ["search", query],
    initialPageParam: null as string | null,
    initialData: { pages: [first], pageParams: [null] },
    staleTime: 60_000,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.GET("/api/v1/listings/search", { params: { query: { ...query, cursor: pageParam ?? undefined } } });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? null,
  });
  const items = results.data.pages.flatMap((p) => p.items);

  return (
    <div className="grid gap-8">
      <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
        {items.map((l) => (
          <ListingCard key={l.id} listing={l} />
        ))}
      </div>
      {results.hasNextPage ? (
        <div className="grid justify-items-center gap-2">
          <Button variant="outline" disabled={results.isFetchingNextPage} onClick={() => results.fetchNextPage()}>
            {results.isFetchingNextPage ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <ChevronDown data-icon="inline-start" />}
            Load more
          </Button>
          {first.total ? (
            <span className="text-sm text-muted-foreground">
              Showing {items.length.toLocaleString()} of {first.total.toLocaleString()}
            </span>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}
