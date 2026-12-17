"use client";

import { Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { useAuth } from "@/lib/auth/auth-provider";
import { here } from "@/lib/next-path";

/** Client-side gate for signed-in pages. The API enforces access anyway; this only avoids a broken page. */
export function RequireAuth({ children, loginPath = "/login" }: { children: ReactNode; loginPath?: string }) {
  const { session } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (session === null) router.replace(`${loginPath}?next=${encodeURIComponent(here())}`);
  }, [session, router, loginPath]);
  if (!session) return <PageLoading />;
  return <>{children}</>;
}

export function PageLoading() {
  return (
    <div className="grid min-h-[50vh] place-items-center text-muted-foreground">
      <Loader2 className="size-6 animate-spin" aria-label="Loading" />
    </div>
  );
}
