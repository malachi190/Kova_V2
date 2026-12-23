"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import { useAuth } from "@/lib/auth/auth-provider";
import type { Schemas } from "@/lib/format";

export const cartKey = ["cart"] as const;
export const addressesKey = ["addresses"] as const;

/** The signed-in person's cart, with live prices and stock. */
export function useCart() {
  const { session } = useAuth();
  return useQuery({
    queryKey: cartKey,
    enabled: !!session,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/cart");
      if (error) throw error;
      return data;
    },
  });
}

/** Set how many of a listing are in the cart (0 removes it). Resolves to an error to show, or null. */
export function useSetCartItem() {
  const queryClient = useQueryClient();
  return async (listingId: string, quantity: number): Promise<unknown> => {
    const params = { path: { listingId } };
    const { data, error } =
      quantity > 0
        ? await api.PUT("/api/v1/cart/items/{listingId}", { params, body: { quantity } })
        : await api.DELETE("/api/v1/cart/items/{listingId}", { params });
    if (data) queryClient.setQueryData<Schemas["CartView"]>(cartKey, data);
    else void queryClient.invalidateQueries({ queryKey: cartKey });
    return error ?? null;
  };
}

export function useAddresses() {
  return useQuery({
    queryKey: addressesKey,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/me/addresses");
      if (error) throw error;
      return data;
    },
  });
}

/** One payment and its orders. Keeps checking quietly while Paystack is confirming. */
export function useCheckout(id: string) {
  return useQuery({
    queryKey: ["checkout", id],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/checkouts/{id}", { params: { path: { id } } });
      if (error) throw error;
      return data;
    },
    refetchInterval: (q) => (q.state.data?.orders.some((o) => o.status === "PENDING_PAYMENT") ? 4000 : false),
  });
}
