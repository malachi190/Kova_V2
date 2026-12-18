"use client";

import { AlertTriangle, LayoutDashboard, Package, Receipt, Settings, Wallet } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Suspense, type ReactNode } from "react";
import { cn } from "cn";

const tabs = [
  { href: "/seller", label: "Overview", icon: LayoutDashboard },
  { href: "/seller/listings", label: "Listings", icon: Package },
  { href: "/seller/orders", label: "Orders", icon: Receipt },
  { href: "/seller/wallet", label: "Wallet", icon: Wallet },
  { href: "/seller/disputes", label: "Disputes", icon: AlertTriangle },
  { href: "/seller/settings", label: "Settings", icon: Settings },
];

export default function SellerLayout({ children }: { children: ReactNode }) {
  return <Shell>{children}</Shell>;
}

function Shell({ children }: { children: ReactNode }) {
  return (
    <div className="mx-auto grid max-w-6xl gap-6 px-4 py-6 sm:px-6 lg:grid-cols-[200px_minmax(0,1fr)] lg:gap-10 lg:py-10">
      <Suspense fallback={<div />}>
        <Nav />
      </Suspense>
      <div className="min-w-0">{children}</div>
    </div>
  );
}

/** Reads the current path, so it sits in its own Suspense boundary (dynamic routes need that). */
function Nav() {
  const path = usePathname();
  return (
    <>
      <nav aria-label="Seller dashboard" className="-mx-4 overflow-x-auto px-4 lg:mx-0 lg:px-0">
        <ul className="flex gap-1 lg:sticky lg:top-24 lg:grid">
          {tabs.map((t) => {
            const active = t.href === "/seller" ? path === "/seller" : path.startsWith(t.href);
            return (
              <li key={t.href}>
                <Link
                  href={t.href}
                  aria-current={active ? "page" : undefined}
                  className={cn(
                    "flex items-center gap-2 rounded-full px-4 py-2.5 text-sm font-semibold whitespace-nowrap transition-colors",
                    active ? "bg-forest text-white" : "text-muted-foreground hover:bg-muted hover:text-foreground",
                  )}
                >
                  <t.icon className="size-4" aria-hidden />
                  {t.label}
                </Link>
              </li>
            );
          })}
        </ul>
      </nav>
    </>
  );
}
