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
      // Refunding orders are few; one page of 100 covers them.
      const { data, error } = await api.GET("/api/v1/admin/orders", { params: { query: { status: ["REFUNDING"], limit: 100 } } });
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

export function useEscrowOverview() {
  return useQuery({
    queryKey: ["admin", "escrow"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/escrow");
      if (error) throw error;
      return data;
    },
  });
}

export function useAdminCategories() {
  return useQuery({
    queryKey: ["admin", "categories"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/categories");
      if (error) throw error;
      return data;
    },
  });
}

export function useModeration(queue: "REPORTED" | "TAKEN_DOWN") {
  return useQuery({
    queryKey: ["admin", "moderation", queue],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/moderation/listings", { params: { query: { queue } } });
      if (error) throw error;
      return data;
    },
  });
}

export function useBannedWords() {
  return useQuery({
    queryKey: ["admin", "moderation", "words"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/moderation/banned-words");
      if (error) throw error;
      return data;
    },
  });
}

export function usePayoutChanges(decided: boolean) {
  return useQuery({
    queryKey: ["admin", "payout-changes", decided],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/payout-changes", { params: { query: { decided } } });
      if (error) throw error;
      return data;
    },
  });
}

export function useReportedPeople(queue: "REPORTED" | "SUSPENDED") {
  return useQuery({
    queryKey: ["admin", "people", queue],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/people", { params: { query: { queue } } });
      if (error) throw error;
      return data;
    },
  });
}

export function useFlaggedChats() {
  return useQuery({
    queryKey: ["admin", "chats", "flagged"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/chats/flagged");
      if (error) throw error;
      return data;
    },
  });
}

/** Opening a whole conversation is written to the audit log, so it isn't refetched on its own. */
export function useAdminChat(id: string) {
  return useQuery({
    queryKey: ["admin", "chats", id],
    staleTime: Infinity,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/chats/{id}", { params: { path: { id } } });
      if (error) throw error;
      return data;
    },
  });
}
