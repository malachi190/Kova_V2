"use client";

import { ArrowRight, Mail, MailCheck, Phone } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { CodeInput, ErrorAlert, Field, FormHeading, PasswordField, SubmitButton, formValues } from "@/components/form";
import { api, describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

/** Seller sign-up: email + phone + password, then the emailed code. The phone is stored, not verified yet. */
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

  if (email === null) {
    return (
      <form onSubmit={signUp} className="grid animate-rise gap-5">
        <FormHeading title="Open your store">
          Already shopping on Kova? Sign in and choose &ldquo;Become a seller&rdquo; instead.
        </FormHeading>
        <Field id="email" label="Email" type="email" autoComplete="email" icon={Mail} required autoFocus />
        <Field id="phone" label="Phone number" type="tel" autoComplete="tel" placeholder="0803 123 4567" icon={Phone} required />
        <PasswordField id="password" label="Password" autoComplete="new-password" minLength={10} required hint="At least 10 characters." />
        <ErrorAlert message={error} />
        <SubmitButton busy={busy} icon={ArrowRight} iconEnd>
          Continue
        </SubmitButton>
        <p className="text-center text-sm text-muted-foreground">
          Have a seller account?{" "}
          <Link href="/vendor/login" className="font-semibold text-primary hover:underline">
            Sign in
          </Link>
        </p>
      </form>
    );
  }
  return (
    <form onSubmit={verify} className="grid animate-rise gap-6">
      <FormHeading title="Confirm your email">
        Enter the 6-digit code we sent to <span className="font-semibold text-foreground">{email}</span>.
      </FormHeading>
      <CodeInput />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={MailCheck}>
        Confirm email
      </SubmitButton>
    </form>
  );
}
