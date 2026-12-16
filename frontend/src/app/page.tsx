import Link from "next/link";
import { buttonVariants } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";

export default function Home() {
  return (
    <div className="grid gap-6">
      <section className="grid gap-2">
        <h1 className="text-3xl font-semibold tracking-tight">Buy and sell without the fear.</h1>
        <p className="text-muted-foreground">
          Kova holds your money until your order arrives. Sellers get paid as soon as you confirm.
        </p>
      </section>
      <Card>
        <CardHeader>
          <CardTitle>Shopping?</CardTitle>
          <CardDescription>No password needed: we email you a code.</CardDescription>
        </CardHeader>
        <CardContent>
          <Link href="/login" className={buttonVariants({ className: "w-full" })}>
            Sign in with email
          </Link>
        </CardContent>
      </Card>
      <Card>
        <CardHeader>
          <CardTitle>Selling?</CardTitle>
          <CardDescription>Open a store, verify your identity, and get paid to your bank.</CardDescription>
        </CardHeader>
        <CardContent className="grid gap-2">
          <Link href="/vendor/signup" className={buttonVariants({ className: "w-full" })}>
            Create a seller account
          </Link>
          <Link href="/vendor/login" className={buttonVariants({ variant: "outline", className: "w-full" })}>
            Seller sign in
          </Link>
        </CardContent>
      </Card>
    </div>
  );
}
