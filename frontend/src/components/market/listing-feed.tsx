"use client";

import { useInfiniteQuery } from "@tanstack/react-query";
import { ChevronDown, Loader2, PackageSearch } from "lucide-react";
import { Empty } from "@/components/market/bits";
import { ListingCard } from "@/components/market/listing-card";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/api/client";
import type { Schemas } from "@/lib/format";

/** The newest-first grid. The first page comes from the server render; more pages load on demand. */
export function ListingFeed({ first }: { first: Schemas["ListingPage"] }) {
  const feed = useInfiniteQuery({
    queryKey: ["listings", "latest"],
    initialPageParam: null as string | null,
    initialData: { pages: [first], pageParams: [null] },
    staleTime: 60_000,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.GET("/api/v1/listings", { params: { query: { limit: 20, cursor: pageParam ?? undefined } } });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? null,
  });
  const items = feed.data.pages.flatMap((p) => p.items);

  if (items.length === 0) {
    return (
      <Empty icon={PackageSearch} title="Nothing listed yet">
        New listings from verified sellers show up here first.
      </Empty>
    );
  }
  return (
    <div className="grid gap-8">
      <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
        {items.map((l) => (
          <ListingCard key={l.id} listing={l} />
        ))}
      </div>
      {feed.hasNextPage ? (
        <Button variant="outline" className="justify-self-center" disabled={feed.isFetchingNextPage} onClick={() => feed.fetchNextPage()}>
          {feed.isFetchingNextPage ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <ChevronDown data-icon="inline-start" />}
          Show more
        </Button>
      ) : null}
    </div>
  );
}
