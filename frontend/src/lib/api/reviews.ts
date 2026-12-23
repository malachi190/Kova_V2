"use client";

import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { api } from "./client";
import type { Schemas } from "@/lib/format";

export function useOrderReview(orderId: string, enabled: boolean) {
  return useQuery({
    queryKey: ["order", orderId, "review"],
    enabled,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/orders/{id}/review", { params: { path: { id: orderId } } });
      if (error) throw error;
      return data;
    },
  });
}

/** A store's reviews, page by page. {@code first} comes from the server render. */
export function useStoreReviews(storeId: string, first?: Schemas["ReviewPage"]) {
  return useInfiniteQuery({
    queryKey: ["store", storeId, "reviews"],
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.GET("/api/v1/stores/{id}/reviews", { params: { path: { id: storeId }, query: { cursor: pageParam, limit: 10 } } });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? undefined,
    initialData: first ? { pages: [first], pageParams: [undefined] } : undefined,
    staleTime: 30_000,
  });
}

export function useSellerTrust(enabled: boolean) {
  return useQuery({
    queryKey: ["seller", "trust"],
    enabled,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/trust");
      if (error) throw error;
      return data;
    },
  });
}
