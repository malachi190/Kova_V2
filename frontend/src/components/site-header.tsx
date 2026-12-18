"use client";

import { BadgeCheck, LayoutDashboard, LogIn, LogOut, Package, Plus, ShieldCheck, Truck, Undo2, UserRound } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Suspense } from "react";
import { Logo } from "@/components/brand/logo";
import { SearchBar } from "@/components/market/search-bar";
import { NotificationBell } from "@/components/notification-bell";
import { Button, buttonVariants } from "@/components/ui/button";
import { useMe } from "@/lib/api/queries";
import { useAuth } from "@/lib/auth/auth-provider";

export function SiteHeader() {
  return (
    <header className="sticky top-0 z-40 border-b border-black/5 bg-background/90 backdrop-blur-md">
      <div className="mx-auto flex h-16 max-w-7xl items-center gap-3 px-4 sm:gap-5 sm:px-6">
        <Link href="/" aria-label="Kova home" className="shrink-0">
          <Logo />
        </Link>
        <div className="flex min-w-0 flex-1 justify-center max-md:hidden">
          <Suspense fallback={null}>
            <HeaderSearch />
          </Suspense>
        </div>
        <div className="flex-1 md:hidden" />
        <Actions />
      </div>
      <div className="px-4 pb-3 md:hidden">
        <Suspense fallback={null}>
          <HeaderSearch />
        </Suspense>
      </div>
    </header>
  );
}

/** Home and search pages have their own big search box, so the header one steps aside there. */
function HeaderSearch() {
  const path = usePathname();
  if (path === "/" || path === "/search") return null;
  return <SearchBar />;
}

function Actions() {
  const { session, signOut } = useAuth();
  const router = useRouter();
  const me = useMe();
  const roles = me.data?.roles ?? [];
  // Admin accounts don't shop or sell: their orders and money tools live in the admin area.
  const admin = roles.includes("ADMIN");
  const ghost = buttonVariants({ variant: "ghost", size: "sm" });

  if (session === undefined) return <div className="h-10" />;
  if (!session) {
    return (
      <nav className="flex shrink-0 items-center gap-1 sm:gap-2">
        <Link href="/login" className={ghost}>
          <LogIn data-icon="inline-start" />
          Sign in
        </Link>
        <Link href="/vendor/signup" className={buttonVariants({ variant: "sun", size: "sm" })}>
          <Plus data-icon="inline-start" />
          Sell
        </Link>
      </nav>
    );
  }
  return (
    <nav className="flex shrink-0 items-center gap-0.5 sm:gap-1">
      {admin ? (
        <Link href="/admin" className={ghost} aria-label="Admin">
          <ShieldCheck data-icon="inline-start" />
          <span className="max-lg:sr-only">Admin</span>
        </Link>
      ) : null}
      {admin ? null : (
        <Link href="/orders" className={ghost} aria-label="Orders">
          <Package data-icon="inline-start" />
          <span className="max-lg:sr-only">Orders</span>
        </Link>
      )}
      <NotificationBell />
      <Link href="/account" className={ghost} aria-label="Account">
        <UserRound data-icon="inline-start" />
        <span className="max-lg:sr-only">Account</span>
      </Link>
      <Button
        variant="ghost"
        size="sm"
        aria-label="Sign out"
        onClick={async () => {
          await signOut();
          router.push("/");
        }}
      >
        <LogOut data-icon="inline-start" />
        <span className="max-xl:sr-only">Sign out</span>
      </Button>
      {admin ? null : roles.includes("VENDOR") ? (
        <Link href="/seller" className={buttonVariants({ variant: "sun", size: "sm", className: "ml-1" })}>
          <LayoutDashboard data-icon="inline-start" />
          <span className="max-sm:sr-only">My store</span>
        </Link>
      ) : (
        <Link href="/account" className={buttonVariants({ variant: "sun", size: "sm", className: "ml-1" })}>
          <Plus data-icon="inline-start" />
          <span className="max-sm:sr-only">Sell</span>
        </Link>
      )}
    </nav>
  );
}

const promises = [
  { icon: BadgeCheck, title: "Verified sellers", body: "Every seller confirms their identity with their BVN before they can list anything." },
  { icon: ShieldCheck, title: "Your money is held", body: "Kova keeps your payment safe and pays the seller only after you confirm delivery." },
  { icon: Truck, title: "Shipped on time, or refunded", body: "If a seller doesn't ship by their date, you get your money back automatically." },
  { icon: Undo2, title: "Something wrong? Tell us", body: "Report a problem within 48 hours of delivery and the payment stays put while we review it." },
];

export function SiteFooter() {
  return (
    <footer className="mt-16 bg-forest text-white/75">
      <div className="mx-auto grid max-w-7xl gap-10 px-4 py-12 sm:px-6">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {promises.map((p) => (
            <div key={p.title} className="flex gap-3">
              <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-white/10 text-sun">
                <p.icon className="size-5" aria-hidden />
              </span>
              <div className="grid gap-1">
                <h3 className="font-sans text-[15px] font-bold text-white">{p.title}</h3>
                <p className="text-sm">{p.body}</p>
              </div>
            </div>
          ))}
        </div>
        <div className="grid gap-8 border-t border-white/10 pt-10 sm:grid-cols-2 lg:grid-cols-[1.4fr_1fr_1fr_1fr]">
          <div className="grid content-start gap-3">
            <Logo tone="sun" className="text-white" />
            <p className="max-w-sm text-sm">
              A marketplace with escrow built in. Shop from verified sellers across Nigeria; your money waits until your order arrives.
            </p>
          </div>
          <FooterLinks
            title="Shop"
            links={[
              ["Just listed", "/search?sort=NEWEST"],
              ["Phones & tablets", "/search?category=PHONES_TABLETS"],
              ["Fashion", "/search?category=FASHION"],
              ["Your orders", "/orders"],
            ]}
          />
          <FooterLinks
            title="Sell"
            links={[
              ["Open a store", "/vendor/signup"],
              ["Seller sign in", "/vendor/login"],
              ["Seller dashboard", "/seller"],
            ]}
          />
          <FooterLinks title="Account" links={[["Sign in", "/login"], ["Your account", "/account"]]} />
        </div>
        <p className="text-sm text-white/50">© 2026 Kova. Payments by Paystack.</p>
      </div>
    </footer>
  );
}

function FooterLinks({ title, links }: { title: string; links: [string, string][] }) {
  return (
    <div className="grid content-start gap-2 text-sm">
      <h3 className="font-sans text-sm font-bold tracking-wide text-white uppercase">{title}</h3>
      {links.map(([label, href]) => (
        <Link key={href} href={href} className="hover:text-white">
          {label}
        </Link>
      ))}
    </div>
  );
}
