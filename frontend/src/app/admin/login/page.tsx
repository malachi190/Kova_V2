"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

export default function AdminLoginPage() {
  const router = useRouter();
  const { signIn } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function login(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const v = formValues(e.currentTarget);
    const result = await sessionCall("admin-login", { email: v.email, password: v.password, totpCode: v.totpCode });
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session);
    router.push("/account");
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Admin sign in</CardTitle>
        <CardDescription>Password plus the code from your authenticator app.</CardDescription>
      </CardHeader>
      <CardContent>
        <form onSubmit={login} className="grid gap-4">
          <Field id="email" label="Email" type="email" autoComplete="username" required />
          <Field id="password" label="Password" type="password" autoComplete="current-password" required />
          <Field id="totpCode" label="Authenticator code" inputMode="numeric" pattern="\d{6}" maxLength={6} autoComplete="one-time-code" required />
          <ErrorAlert message={error} />
          <Button type="submit" disabled={busy}>
            Sign in
          </Button>
        </form>
      </CardContent>
    </Card>
  );
}
