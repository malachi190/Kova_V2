"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "./client";

export function useOrder(id: string) {
  return useQuery({
    queryKey: ["order", id],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/orders/{id}", { params: { path: { id } } });
      if (error) throw error;
      return data;
    },
    // Waiting on Paystack or a refund: keep checking quietly.
    refetchInterval: (q) => (q.state.data?.status === "PENDING_PAYMENT" || q.state.data?.status === "REFUNDING" ? 4000 : false),
  });
}
