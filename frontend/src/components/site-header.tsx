"use client";

import { BadgeCheck, LayoutDashboard, LogIn, LogOut, MessageCircle, Package, Plus, ShieldCheck, ShoppingCart, Truck, Undo2, UserRound } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Suspense } from "react";
import { cn } from "cn";
import { Logo } from "@/components/brand/logo";
import { SearchBar } from "@/components/market/search-bar";
import { NotificationBell } from "@/components/notification-bell";
import { Button, buttonVariants } from "@/components/ui/button";
import { useCart } from "@/lib/api/cart";
import { useChatConnection, useUnreadChats } from "@/lib/api/chat";
import { useMe } from "@/lib/api/queries";
import { useAuth } from "@/lib/auth/auth-provider";

export function SiteHeader() {
  // Signed in, a phone's header holds six buttons: the logo keeps only its mark.
  const { session } = useAuth();
  return (
    <header className="sticky top-0 z-40 border-b border-black/5 bg-background/90 backdrop-blur-md">
      <div className="mx-auto flex h-16 max-w-7xl items-center gap-2 px-4 sm:gap-5 sm:px-6">
        <Link href="/" aria-label="Kova home" className={cn("shrink-0 max-[345px]:[&_.font-display]:sr-only", session && "max-[430px]:[&_.font-display]:sr-only")}>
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
  // Without its label a button is a 40px circle with the icon in the middle.
  const item = cn(ghost, "max-lg:w-10 max-lg:px-0 lg:px-3");
  const sell = buttonVariants({ variant: "sun", size: "sm", className: "ml-1 max-sm:w-10 max-sm:px-0" });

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
    <nav className="flex shrink-0 items-center sm:gap-1">
      {admin ? (
        <Link href="/admin" className={item} aria-label="Admin">
          <ShieldCheck className="size-5 lg:size-4" />
          <span className="max-lg:sr-only">Admin</span>
        </Link>
      ) : null}
      {admin ? null : (
        <Link href="/orders" className={item} aria-label="Orders">
          <Package className="size-5 lg:size-4" />
          <span className="max-lg:sr-only">Orders</span>
        </Link>
      )}
      {admin || !me.data ? null : <ChatLink className={item} />}
      {admin ? null : <CartLink className={item} />}
      <NotificationBell />
      <Link href="/account" className={item} aria-label="Account">
        <UserRound className="size-5 lg:size-4" />
        <span className="max-lg:sr-only">Account</span>
      </Link>
      <Button
        variant="ghost"
        size="sm"
        className="max-xl:w-10 max-xl:px-0 max-sm:hidden"
        aria-label="Sign out"
        onClick={async () => {
          await signOut();
          router.push("/");
        }}
      >
        <LogOut />
        <span className="max-xl:sr-only">Sign out</span>
      </Button>
      {admin ? null : roles.includes("VENDOR") ? (
        <Link href="/seller" className={sell} aria-label="My store">
          <LayoutDashboard className="size-5 sm:size-4" />
          <span className="max-sm:sr-only">My store</span>
        </Link>
      ) : (
        <Link href="/account" className={sell} aria-label="Sell">
          <Plus className="size-5 sm:size-4" />
          <span className="max-sm:sr-only">Sell</span>
        </Link>
      )}
    </nav>
  );
}

/** Messages, with how many chats have something new. Also keeps the tab's live connection. */
function ChatLink({ className }: { className: string }) {
  useChatConnection();
  const unread = useUnreadChats().data ?? 0;
  return (
    <Link href="/messages" className={cn(className, "relative")} aria-label={unread ? `Messages, ${unread} unread` : "Messages"}>
      <MessageCircle className="size-5 lg:size-4" />
      <span className="max-lg:sr-only">Messages</span>
      {unread ? (
        <span className="grid h-5 min-w-5 max-lg:absolute max-lg:-top-0.5 max-lg:-right-0.5 max-lg:ring-2 max-lg:ring-background place-items-center rounded-full bg-sun px-1 text-[11px] font-bold text-forest tabular-nums">{unread > 9 ? "9+" : unread}</span>
      ) : null}
    </Link>
  );
}

function CartLink({ className }: { className: string }) {
  const units = useCart().data?.units ?? 0;
  return (
    <Link href="/cart" className={cn(className, "relative")} aria-label={units ? `Cart, ${units} ${units === 1 ? "item" : "items"}` : "Cart"}>
      <ShoppingCart className="size-5 lg:size-4" />
      <span className="max-lg:sr-only">Cart</span>
      {units ? (
        <span className="grid h-5 min-w-5 max-lg:absolute max-lg:-top-0.5 max-lg:-right-0.5 max-lg:ring-2 max-lg:ring-background place-items-center rounded-full bg-sun px-1 text-[11px] font-bold text-forest tabular-nums">{units}</span>
      ) : null}
    </Link>
  );
}

const promises = [
  { icon: BadgeCheck, title: "Verified sellers", body: "Every seller confirms their identity with their BVN before they can list anything." },
  { icon: ShieldCheck, title: "Your money is held", body: "Kova keeps your payment safe and pays the seller only after you confirm delivery." },
  { icon: Truck, title: "Shipped on time, or refunded", body: "If a seller doesn't ship by their date, you get your money back automatically." },
  { icon: Undo2, title: "Something wrong? Tell us", body: "Report a problem within 24 hours of delivery and the payment stays put while we review it." },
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
              ["Phones & tablets", "/search?category=phones-tablets"],
              ["Fashion", "/search?category=fashion"],
              ["Your orders", "/orders"],
              ["Messages", "/messages"],
              ["Your cart", "/cart"],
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
