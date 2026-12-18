"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "./client";
import type { Schemas } from "@/lib/format";

export function useAdminWithdrawals(status?: Schemas["WithdrawalView"]["status"]) {
  return useQuery({
    queryKey: ["admin", "withdrawals", status ?? "all"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/withdrawals", { params: { query: status ? { status } : {} } });
      if (error) throw error;
      return data;
    },
  });
}

export function useAdminDisputes(status?: Schemas["DisputeView"]["status"]) {
  return useQuery({
    queryKey: ["admin", "disputes", status ?? "all"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/disputes", { params: { query: status ? { status } : {} } });
      if (error) throw error;
      return data;
    },
  });
}

export function useHeldPayments() {
  return useQuery({
    queryKey: ["admin", "held-payments"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/orders/held-payments");
      if (error) throw error;
      return data.items;
    },
  });
}

/** Orders whose refund Paystack refused: they wait in REFUNDING with a failed refund. */
export function useFailedRefunds() {
  return useQuery({
    queryKey: ["admin", "failed-refunds"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/orders", { params: { query: { status: ["REFUNDING"] } } });
      if (error) throw error;
      return data.items.filter((o) => o.refund?.status === "FAILED");
    },
  });
}

export function useReconciliation() {
  return useQuery({
    queryKey: ["admin", "reconciliation"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/reconciliation");
      if (error) throw error;
      return data;
    },
  });
}

/** Every order (newest first, up to 200), optionally only some statuses. */
export function useAdminOrders(statuses?: Schemas["OrderView"]["status"][]) {
  return useQuery({
    queryKey: ["admin", "orders", statuses?.join(",") ?? "all"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/orders", { params: { query: statuses ? { status: statuses } : {} } });
      if (error) throw error;
      return data.items;
    },
  });
}

export function useAdminOrder(id: string) {
  return useQuery({
    queryKey: ["admin", "order", id],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/orders/{id}", { params: { path: { id } } });
      if (error) throw error;
      return data;
    },
  });
}
