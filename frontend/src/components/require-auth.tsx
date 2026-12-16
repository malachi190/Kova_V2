"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { useAuth } from "@/lib/auth/auth-provider";

/** Client-side gate for signed-in pages. The API enforces access anyway; this only avoids a broken page. */
export function RequireAuth({ children, loginPath = "/login" }: { children: ReactNode; loginPath?: string }) {
  const { session } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (session === null) router.replace(loginPath);
  }, [session, router, loginPath]);
  if (!session) return <p className="text-sm text-muted-foreground">Loading…</p>;
  return <>{children}</>;
}
