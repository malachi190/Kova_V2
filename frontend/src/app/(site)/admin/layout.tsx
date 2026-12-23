"use client";

import { AlertTriangle, Banknote, CreditCard, Flag, FolderTree, Landmark, LayoutDashboard, MessagesSquare, Package, Scale, UserRoundX, Vault } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Suspense, type ReactNode } from "react";
import { cn } from "cn";

const tabs = [
  { href: "/admin", label: "Overview", icon: LayoutDashboard },
  { href: "/admin/escrow", label: "Escrow", icon: Vault },
  { href: "/admin/orders", label: "Orders", icon: Package },
  { href: "/admin/categories", label: "Categories", icon: FolderTree },
  { href: "/admin/moderation", label: "Moderation", icon: Flag },
  { href: "/admin/people", label: "People", icon: UserRoundX },
  { href: "/admin/chats", label: "Chats", icon: MessagesSquare },
  { href: "/admin/withdrawals", label: "Withdrawals", icon: Banknote },
  { href: "/admin/payout-changes", label: "Payout accounts", icon: Landmark },
  { href: "/admin/disputes", label: "Disputes", icon: AlertTriangle },
  { href: "/admin/payments", label: "Payments", icon: CreditCard },
  { href: "/admin/reconciliation", label: "Reconciliation", icon: Scale },
];

export default function AdminLayout({ children }: { children: ReactNode }) {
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
      <nav aria-label="Admin" className="-mx-4 overflow-x-auto px-4 lg:mx-0 lg:px-0">
        <p className="mb-2 hidden px-4 text-xs font-bold tracking-wide text-muted-foreground uppercase lg:block">Kova admin</p>
        <ul className="flex gap-1 lg:sticky lg:top-24 lg:grid">
          {tabs.map((t) => {
            const active = t.href === "/admin" ? path === "/admin" : path.startsWith(t.href);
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
