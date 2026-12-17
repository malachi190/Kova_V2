"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "./client";

export const sellerKeys = {
  wallet: ["seller", "wallet"] as const,
  summary: ["seller", "summary"] as const,
  listings: ["seller", "listings"] as const,
  listing: (id: string) => ["seller", "listing", id] as const,
  disputes: ["seller", "disputes"] as const,
};

export function useWallet() {
  return useQuery({
    queryKey: sellerKeys.wallet,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/wallet");
      if (error) throw error;
      return data;
    },
    // A withdrawal in flight settles within seconds to minutes.
    refetchInterval: (q) => (q.state.data?.withdrawals.some((w) => ["QUEUED", "PROCESSING"].includes(w.status)) ? 5000 : false),
  });
}

export function useSellerSummary() {
  return useQuery({
    queryKey: sellerKeys.summary,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/orders/summary");
      if (error) throw error;
      return data;
    },
  });
}

export function useMyListings() {
  return useQuery({
    queryKey: sellerKeys.listings,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/listings");
      if (error) throw error;
      return data;
    },
  });
}
