"use client";

import Link from "next/link";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { ErrorAlert, Field, formValues } from "@/components/form";
import { RequireAuth } from "@/components/require-auth";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { describe, sessionCall } from "@/lib/api/client";
import { keys, useMe } from "@/lib/api/queries";
import { useAuth } from "@/lib/auth/auth-provider";

export default function AccountPage() {
  return (
    <RequireAuth>
      <Account />
    </RequireAuth>
  );
}

function Account() {
  const { data: me, isLoading } = useMe();
  if (isLoading || !me) return <p className="text-sm text-muted-foreground">Loading…</p>;
  const isVendor = me.roles.includes("VENDOR");

  return (
    <div className="grid gap-4">
      <Card>
        <CardHeader>
          <CardTitle>{me.displayName ?? me.email}</CardTitle>
          <CardDescription>{me.email}</CardDescription>
        </CardHeader>
        <CardContent className="flex flex-wrap gap-2">
          {me.roles.map((role) => (
            <Badge key={role} variant="secondary">
              {role.toLowerCase()}
            </Badge>
          ))}
          {me.phone ? (
            <Badge variant={me.phoneVerified ? "secondary" : "outline"}>
              {me.phone} {me.phoneVerified ? "✓" : "(unverified)"}
            </Badge>
          ) : null}
        </CardContent>
      </Card>
      {isVendor ? (
        <Link href="/vendor/onboarding" className={buttonVariants()}>
          Go to my store
        </Link>
      ) : me.roles.includes("ADMIN") ? null : (
        <BecomeSeller />
      )}
    </div>
  );
}

function BecomeSeller() {
  const { signIn } = useAuth();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const v = formValues(e.currentTarget);
    const result = await sessionCall("become-seller", { password: v.password, phone: v.phone }, true);
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session); // new token carries the VENDOR role
    await queryClient.invalidateQueries({ queryKey: keys.me });
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Become a seller</CardTitle>
        <CardDescription>Sellers sign in with a password, because they hold money on Kova.</CardDescription>
      </CardHeader>
      <CardContent>
        {open ? (
          <form onSubmit={submit} className="grid gap-4">
            <Field id="phone" label="Phone number" type="tel" placeholder="0803 123 4567" required />
            <Field id="password" label="Choose a password" type="password" autoComplete="new-password" minLength={10} required hint="At least 10 characters." />
            <ErrorAlert message={error} />
            <Button type="submit" disabled={busy}>
              Become a seller
            </Button>
          </form>
        ) : (
          <Button variant="outline" className="w-full" onClick={() => setOpen(true)}>
            Start selling
          </Button>
        )}
      </CardContent>
    </Card>
  );
}
