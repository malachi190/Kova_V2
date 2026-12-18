"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "./client";

/** The public category tree (buyers' view: hidden ones left out). Changes rarely, so kept for 5 minutes. */
export function useCategories() {
  return useQuery({
    queryKey: ["categories"],
    staleTime: 5 * 60_000,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/listings/categories");
      if (error) throw error;
      return data;
    },
  });
}
