"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { api, describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

/** Vendor sign-up: email + phone + password, then the emailed code. */
export default function VendorSignupPage() {
  const router = useRouter();
  const { signIn } = useAuth();
  const [email, setEmail] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function signUp(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const v = formValues(e.currentTarget);
    const { error } = await api.POST("/api/v1/auth/vendor/signup", {
      body: { email: v.email, phone: v.phone, password: v.password },
    });
    setBusy(false);
    if (error) return setError(describe(error));
    setEmail(v.email);
  }

  async function verify(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { code } = formValues(e.currentTarget);
    const result = await sessionCall("vendor-signup-verify", { email, code });
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session);
    router.push("/vendor/onboarding");
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Create a seller account</CardTitle>
        <CardDescription>
          {email ? `Enter the 6-digit code we sent to ${email}.` : "Already buying on Kova? Sign in and choose \"Become a seller\"."}
        </CardDescription>
      </CardHeader>
      <CardContent>
        {email === null ? (
          <form onSubmit={signUp} className="grid gap-4">
            <Field id="email" label="Email" type="email" autoComplete="email" required />
            <Field id="phone" label="Phone number" type="tel" autoComplete="tel" placeholder="0803 123 4567" required />
            <Field id="password" label="Password" type="password" autoComplete="new-password" minLength={10} required hint="At least 10 characters." />
            <ErrorAlert message={error} />
            <Button type="submit" disabled={busy}>
              Continue
            </Button>
            <p className="text-center text-sm text-muted-foreground">
              Have an account?{" "}
              <Link href="/vendor/login" className="underline">
                Sign in
              </Link>
            </p>
          </form>
        ) : (
          <form onSubmit={verify} className="grid gap-4">
            <Field id="code" label="Code" inputMode="numeric" pattern="\d{6}" maxLength={6} autoComplete="one-time-code" required />
            <ErrorAlert message={error} />
            <Button type="submit" disabled={busy}>
              Verify email
            </Button>
          </form>
        )}
      </CardContent>
    </Card>
  );
}
