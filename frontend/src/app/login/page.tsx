"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { api, describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

/** Passwordless buyer sign-in: email → 6-digit code. */
export default function BuyerLoginPage() {
  const router = useRouter();
  const { signIn } = useAuth();
  const [email, setEmail] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function sendCode(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { email } = formValues(e.currentTarget);
    const { error } = await api.POST("/api/v1/auth/buyer/code", { body: { email } });
    setBusy(false);
    if (error) return setError(describe(error));
    setEmail(email);
  }

  async function verify(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { code } = formValues(e.currentTarget);
    const result = await sessionCall("buyer-verify", { email, code });
    setBusy(false);
    if (!result.ok) {
      if (result.problem.code === "PASSWORD_LOGIN_REQUIRED") return router.push("/vendor/login");
      return setError(describe(result.problem));
    }
    signIn(result.session);
    router.push("/account");
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Sign in</CardTitle>
        <CardDescription>
          {email ? `Enter the 6-digit code we sent to ${email}.` : "We'll email you a code. No password needed."}
        </CardDescription>
      </CardHeader>
      <CardContent>
        {email === null ? (
          <form onSubmit={sendCode} className="grid gap-4">
            <Field id="email" label="Email" type="email" autoComplete="email" required />
            <ErrorAlert message={error} />
            <Button type="submit" disabled={busy}>
              Email me a code
            </Button>
          </form>
        ) : (
          <form onSubmit={verify} className="grid gap-4">
            <Field id="code" label="Code" inputMode="numeric" pattern="\d{6}" maxLength={6} autoComplete="one-time-code" required />
            <ErrorAlert message={error} />
            <Button type="submit" disabled={busy}>
              Sign in
            </Button>
            <Button type="button" variant="ghost" onClick={() => setEmail(null)}>
              Use a different email
            </Button>
          </form>
        )}
      </CardContent>
    </Card>
  );
}
