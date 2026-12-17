"use client";

import { ShieldAlert, Store } from "lucide-react";
import Link from "next/link";
import type { ReactNode } from "react";
import { Empty } from "@/components/market/bits";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { useMe } from "@/lib/api/queries";

/**
 * Page-level gates for the seller dashboard and admin screens. They sit inside each page (not the
 * layout) so the page segment always renders, which Next's instant-navigation check needs. The API
 * enforces the same roles; these only avoid showing a broken page.
 */
export function SellerOnly({ children }: { children: ReactNode }) {
  return (
    <RequireAuth loginPath="/vendor/login">
      <Role role="VENDOR" fallback={<NotSeller />}>
        {children}
      </Role>
    </RequireAuth>
  );
}

export function AdminOnly({ children }: { children: ReactNode }) {
  return (
    <RequireAuth loginPath="/admin/login">
      <Role
        role="ADMIN"
        fallback={
          <Empty icon={ShieldAlert} title="Admins only">
            Sign in with an admin account to see this page.
          </Empty>
        }
      >
        {children}
      </Role>
    </RequireAuth>
  );
}

function Role({ role, fallback, children }: { role: string; fallback: ReactNode; children: ReactNode }) {
  const me = useMe();
  if (me.isLoading) return <PageLoading />;
  return me.data?.roles.includes(role) ? <>{children}</> : <>{fallback}</>;
}

function NotSeller() {
  return (
    <Empty icon={Store} title="Open a store to sell">
      <p className="mb-4">Your seller dashboard appears here once you&apos;ve set up a store.</p>
      <Link href="/account" className={buttonVariants()}>
        <Store data-icon="inline-start" /> Become a seller
      </Link>
    </Empty>
  );
}
