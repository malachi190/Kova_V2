"use client";

import { LogIn, LogOut, Store, UserRound } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Logo } from "@/components/brand/logo";
import { Button, buttonVariants } from "@/components/ui/button";
import { useAuth } from "@/lib/auth/auth-provider";

export function SiteHeader() {
  const { session, signOut } = useAuth();
  const router = useRouter();
  return (
    <header className="sticky top-0 z-40 border-b border-black/5 bg-background/85 backdrop-blur-md">
      <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-3 px-4 sm:px-6">
        <Link href="/" aria-label="Kova home">
          <Logo />
        </Link>
        <nav className="flex items-center gap-1 sm:gap-2">
          {session === undefined ? null : session ? (
            <>
              <Link href="/account" className={buttonVariants({ variant: "ghost", size: "sm" })}>
                <UserRound data-icon="inline-start" />
                Account
              </Link>
              <Button
                variant="outline"
                size="sm"
                onClick={async () => {
                  await signOut();
                  router.push("/");
                }}
              >
                <LogOut data-icon="inline-start" />
                <span className="max-sm:sr-only">Sign out</span>
              </Button>
            </>
          ) : (
            <>
              <Link href="/login" className={buttonVariants({ variant: "ghost", size: "sm" })}>
                <LogIn data-icon="inline-start" />
                Sign in
              </Link>
              <Link href="/vendor/signup" className={buttonVariants({ size: "sm" })}>
                <Store data-icon="inline-start" />
                Sell on Kova
              </Link>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}

export function SiteFooter() {
  return (
    <footer className="bg-forest text-white/70">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-4 py-8 text-sm sm:px-6">
        <Logo tone="sun" className="text-white" />
        <nav className="flex flex-wrap gap-x-6 gap-y-2">
          <Link href="/login" className="hover:text-white">
            Sign in
          </Link>
          <Link href="/vendor/signup" className="hover:text-white">
            Sell on Kova
          </Link>
          <Link href="/vendor/login" className="hover:text-white">
            Seller sign in
          </Link>
        </nav>
        <p className="w-full text-white/50 sm:w-auto">© 2026 Kova</p>
      </div>
    </footer>
  );
}
