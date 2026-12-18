"use client";

import { ArrowLeft, KeyRound, Mail, RotateCw, Send } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { CodeInput, ErrorAlert, Field, FormHeading, PasswordField, SubmitButton, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { api, describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

/** Forgot password (seller accounts): email → 6-digit code + new password → signed in. */
export default function ForgotPasswordPage() {
  const router = useRouter();
  const { signIn } = useAuth();
  const [email, setEmail] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function sendCode(to: string) {
    setBusy(true);
    setError(null);
    setNotice(null);
    const { error } = await api.POST("/api/v1/auth/password/forgot", { body: { email: to } });
    setBusy(false);
    if (error) return setError(describe(error));
    setEmail(to);
  }

  async function reset(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = formValues(e.currentTarget);
    if (v.newPassword !== v.confirm) return setError("The two passwords don't match.");
    setBusy(true);
    setError(null);
    const result = await sessionCall("password-reset", { email, code: v.code, newPassword: v.newPassword });
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session);
    router.push("/seller");
  }

  if (email === null) {
    return (
      <form
        onSubmit={(e) => {
          e.preventDefault();
          void sendCode(formValues(e.currentTarget).email);
        }}
        className="grid animate-rise gap-5"
      >
        <FormHeading title="Forgot your password?">Enter your store&apos;s email and we&apos;ll send you a code to set a new one.</FormHeading>
        <Field id="email" label="Email" type="email" autoComplete="username" icon={Mail} required autoFocus />
        <ErrorAlert message={error} />
        <SubmitButton busy={busy} icon={Send}>
          Send code
        </SubmitButton>
        <Link href="/vendor/login" className="flex items-center justify-center gap-1.5 text-sm font-semibold text-primary hover:underline">
          <ArrowLeft className="size-4" aria-hidden /> Back to sign in
        </Link>
      </form>
    );
  }

  return (
    <form onSubmit={reset} className="grid animate-rise gap-5">
      <FormHeading title="Set a new password">
        If <span className="font-semibold text-foreground">{email}</span> has a Kova store, we&apos;ve sent it a 6-digit code. It works for 10
        minutes.
      </FormHeading>
      <CodeInput />
      <PasswordField id="newPassword" label="New password" autoComplete="new-password" minLength={10} required hint="At least 10 characters." />
      <PasswordField id="confirm" label="Type it again" autoComplete="new-password" minLength={10} required />
      <ErrorAlert message={error} />
      {notice ? <p className="text-sm text-muted-foreground">{notice}</p> : null}
      <SubmitButton busy={busy} icon={KeyRound}>
        Save password and sign in
      </SubmitButton>
      <p className="text-center text-sm text-muted-foreground">
        This signs you out on your other devices.
      </p>
      <div className="flex flex-wrap items-center justify-center gap-2">
        <Button
          type="button"
          variant="ghost"
          size="sm"
          disabled={busy}
          onClick={async () => {
            await sendCode(email);
            setNotice("We sent a new code. Use the newest one.");
          }}
        >
          <RotateCw data-icon="inline-start" /> Send a new code
        </Button>
        <Button type="button" variant="ghost" size="sm" onClick={() => setEmail(null)}>
          <Mail data-icon="inline-start" /> Use another email
        </Button>
      </div>
    </form>
  );
}
