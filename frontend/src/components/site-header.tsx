"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/lib/auth/auth-provider";

export function SiteHeader() {
  const { session, signOut } = useAuth();
  const router = useRouter();
  return (
    <header className="border-b bg-background">
      <div className="mx-auto flex h-14 max-w-md items-center justify-between px-4">
        <Link href="/" className="text-lg font-semibold tracking-tight">
          Kova
        </Link>
        <nav className="flex items-center gap-2 text-sm">
          {session === undefined ? null : session ? (
            <>
              <Link href="/account" className="hover:underline">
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
                Sign out
              </Button>
            </>
          ) : (
            <>
              <Link href="/login" className="hover:underline">
                Sign in
              </Link>
              <Link href="/vendor/signup" className="hover:underline">
                Sell on Kova
              </Link>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}
