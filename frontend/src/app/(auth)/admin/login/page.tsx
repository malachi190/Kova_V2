"use client";

import { Mail, ShieldCheck } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { CodeInput, ErrorAlert, Field, FormHeading, PasswordField, SubmitButton, formValues } from "@/components/form";
import { describe, sessionCall } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";
import { nextPath } from "@/lib/next-path";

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
    router.push(nextPath("/admin"));
  }

  return (
    <form onSubmit={login} className="grid animate-rise gap-5">
      <FormHeading title="Admin sign in">Password, then the code from your authenticator app.</FormHeading>
      <Field id="email" label="Email" type="email" autoComplete="username" icon={Mail} required autoFocus />
      <PasswordField id="password" label="Password" autoComplete="current-password" required />
      <CodeInput id="totpCode" label="Authenticator code" autoFocus={false} />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={ShieldCheck}>
        Sign in
      </SubmitButton>
    </form>
  );
}
