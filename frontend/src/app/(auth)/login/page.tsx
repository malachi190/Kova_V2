"use client";

import { ArrowLeft, LogIn, Mail } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { CodeInput, ErrorAlert, Field, FormHeading, SubmitButton, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { api, describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";
import { nextPath } from "@/lib/next-path";

/** Passwordless buyer sign-in: email, then the 6-digit code. The account is created on first use. */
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
      if (result.problem.code === "PASSWORD_LOGIN_REQUIRED") return router.push(`/vendor/login${window.location.search}`);
      return setError(describe(result.problem));
    }
    signIn(result.session);
    router.push(nextPath("/"));
  }

  if (email === null) {
    return (
      <form onSubmit={sendCode} className="grid animate-rise gap-6">
        <FormHeading title="Sign in to shop">No password. We&apos;ll email you a code. New here? This creates your account.</FormHeading>
        <Field id="email" label="Email" type="email" autoComplete="email" placeholder="you@example.com" icon={Mail} required autoFocus />
        <ErrorAlert message={error} />
        <SubmitButton busy={busy} icon={Mail}>
          Email me a code
        </SubmitButton>
        <p className="text-center text-sm text-muted-foreground">
          Selling on Kova?{" "}
          <Link href="/vendor/login" className="font-semibold text-primary hover:underline">
            Seller sign in
          </Link>
        </p>
      </form>
    );
  }
  return (
    <form onSubmit={verify} className="grid animate-rise gap-6">
      <FormHeading title="Check your email">
        We sent a 6-digit code to <span className="font-semibold text-foreground">{email}</span>. It works for 10 minutes.
      </FormHeading>
      <CodeInput />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={LogIn}>
        Sign in
      </SubmitButton>
      <Button type="button" variant="ghost" onClick={() => setEmail(null)}>
        <ArrowLeft data-icon="inline-start" />
        Use a different email
      </Button>
    </form>
  );
}
