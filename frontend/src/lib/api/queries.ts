"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "./client";
import { useAuth } from "@/lib/auth/auth-provider";

export const keys = {
  me: ["me"] as const,
  vendorProfile: ["vendor", "profile"] as const,
  banks: ["vendor", "banks"] as const,
};

export function useMe() {
  const { session } = useAuth();
  return useQuery({
    queryKey: keys.me,
    enabled: !!session,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/me");
      if (error) throw error;
      return data;
    },
  });
}

/** The vendor's store, or null if they have not created it yet. Polls while KYC is being checked. */
export function useVendorProfile(enabled: boolean) {
  return useQuery({
    queryKey: keys.vendorProfile,
    enabled,
    queryFn: async () => {
      const { data, error, response } = await api.GET("/api/v1/vendor/profile");
      if (response.status === 404) return null;
      if (error) throw error;
      return data;
    },
    refetchInterval: (query) => (query.state.data?.kyc.status === "PENDING" ? 3000 : false),
  });
}

export function useBanks() {
  return useQuery({
    queryKey: keys.banks,
    staleTime: Infinity,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/banks");
      if (error) throw error;
      return data;
    },
  });
}
