"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

export default function VendorLoginPage() {
  const router = useRouter();
  const { signIn } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function login(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const v = formValues(e.currentTarget);
    const result = await sessionCall("login", { identifier: v.identifier, password: v.password });
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session);
    router.push("/vendor/onboarding");
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Seller sign in</CardTitle>
        <CardDescription>Use your email, or your phone number once it is verified.</CardDescription>
      </CardHeader>
      <CardContent>
        <form onSubmit={login} className="grid gap-4">
          <Field id="identifier" label="Email or phone" autoComplete="username" required />
          <Field id="password" label="Password" type="password" autoComplete="current-password" required />
          <ErrorAlert message={error} />
          <Button type="submit" disabled={busy}>
            Sign in
          </Button>
          <p className="text-center text-sm text-muted-foreground">
            New here?{" "}
            <Link href="/vendor/signup" className="underline">
              Create a seller account
            </Link>
          </p>
        </form>
      </CardContent>
    </Card>
  );
}
