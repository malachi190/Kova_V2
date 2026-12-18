"use client";

import { LogIn, Mail } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, FormHeading, PasswordField, SubmitButton, formValues } from "@/components/form";
import { describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";
import { nextPath } from "@/lib/next-path";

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
    const result = await sessionCall("login", { email: v.email, password: v.password });
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session);
    router.push(nextPath("/seller"));
  }

  return (
    <form onSubmit={login} className="grid animate-rise gap-5">
      <FormHeading title="Welcome back">Sign in to your store.</FormHeading>
      <Field id="email" label="Email" type="email" autoComplete="username" icon={Mail} required autoFocus />
      <div className="grid gap-1.5">
        <PasswordField id="password" label="Password" autoComplete="current-password" required />
        <Link href="/vendor/forgot-password" className="justify-self-end text-sm font-semibold text-primary hover:underline">
          Forgot password?
        </Link>
      </div>
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={LogIn}>
        Sign in
      </SubmitButton>
      <p className="text-center text-sm text-muted-foreground">
        New to selling?{" "}
        <Link href="/vendor/signup" className="font-semibold text-primary hover:underline">
          Open your store
        </Link>
      </p>
    </form>
  );
}
