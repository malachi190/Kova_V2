"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { ErrorAlert, Field, formValues } from "@/components/form";
import { RequireAuth } from "@/components/require-auth";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { api, describe } from "@/lib/api/client";
import { keys, useBanks, useMe, useVendorProfile } from "@/lib/api/queries";

/**
 * Seller onboarding, one step at a time: store → phone → identity (BVN) → payout account.
 * Each step unlocks the next; the API enforces the same order.
 */
export default function VendorOnboardingPage() {
  return (
    <RequireAuth loginPath="/vendor/login">
      <Onboarding />
    </RequireAuth>
  );
}

function Onboarding() {
  const me = useMe();
  const isVendor = me.data?.roles.includes("VENDOR") ?? false;
  const profile = useVendorProfile(isVendor);

  if (me.isLoading || (isVendor && profile.isLoading)) {
    return <p className="text-sm text-muted-foreground">Loading…</p>;
  }
  if (!isVendor) {
    return <p className="text-sm">This page is for sellers. Use &quot;Become a seller&quot; on your account page.</p>;
  }

  const store = profile.data;
  const phoneVerified = me.data?.phoneVerified ?? false;
  const kyc = store?.kyc.status;
  const bank = store?.bankAccount.status;

  return (
    <div className="grid gap-4">
      <h1 className="text-2xl font-semibold tracking-tight">{store ? store.storeName : "Set up your store"}</h1>

      <Step n={1} title="Your store" done={!!store}>
        {store ? (
          <p className="text-sm text-muted-foreground">
            Legal name: {[store.firstName, store.middleName, store.lastName].filter(Boolean).join(" ")}
          </p>
        ) : (
          <CreateStore />
        )}
      </Step>

      <Step n={2} title="Verify your phone" done={phoneVerified} locked={!store}>
        {!phoneVerified && store ? <VerifyPhone currentPhone={me.data?.phone ?? ""} /> : null}
      </Step>

      <Step n={3} title="Verify your identity" done={kyc === "VERIFIED"} locked={!store || !phoneVerified}>
        {kyc === "PENDING" ? (
          <p className="text-sm text-muted-foreground">Checking your BVN… this page updates by itself.</p>
        ) : kyc === "UNVERIFIED" || kyc === "REJECTED" ? (
          <SubmitKyc rejectedReason={kyc === "REJECTED" ? store?.kyc.failureReason : null} />
        ) : kyc === "VERIFIED" ? (
          <p className="text-sm text-muted-foreground">BVN ending {store?.kyc.bvnLast4} verified.</p>
        ) : null}
      </Step>

      <Step n={4} title="Payout account" done={bank === "VERIFIED"} locked={kyc !== "VERIFIED"}>
        {bank === "VERIFIED" ? (
          <p className="text-sm text-muted-foreground">
            {store?.bankAccount.accountName} · {store?.bankAccount.bankName} {store?.bankAccount.accountNumber}
          </p>
        ) : kyc === "VERIFIED" ? (
          <SetBankAccount />
        ) : null}
      </Step>

      {store?.canSell && bank === "VERIFIED" ? (
        <p className="rounded-lg bg-background p-4 text-sm ring-1 ring-foreground/10">
          You&apos;re all set. Listing products arrives in the next release.
        </p>
      ) : null}
    </div>
  );
}

function Step({ n, title, done, locked, children }: { n: number; title: string; done: boolean; locked?: boolean; children?: ReactNode }) {
  return (
    <Card className={locked ? "opacity-50" : undefined}>
      <CardHeader>
        <CardTitle className="flex items-center justify-between">
          <span>
            {n}. {title}
          </span>
          {done ? <Badge variant="secondary">Done</Badge> : locked ? <Badge variant="outline">Locked</Badge> : null}
        </CardTitle>
      </CardHeader>
      {locked ? null : <CardContent>{children}</CardContent>}
    </Card>
  );
}

/** Shared submit state for the step forms. */
function useSubmit() {
  const queryClient = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  async function run(call: () => Promise<{ error?: unknown }>) {
    setBusy(true);
    setError(null);
    const { error } = await call();
    setBusy(false);
    if (error) {
      setError(describe(error as Parameters<typeof describe>[0]));
      return false;
    }
    await queryClient.invalidateQueries({ queryKey: keys.vendorProfile });
    await queryClient.invalidateQueries({ queryKey: keys.me });
    return true;
  }
  return { error, busy, run };
}

function CreateStore() {
  const { error, busy, run } = useSubmit();
  return (
    <form
      className="grid gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        const v = formValues(e.currentTarget);
        void run(() =>
          api.POST("/api/v1/vendor/profile", {
            body: { storeName: v.storeName, firstName: v.firstName, middleName: v.middleName || undefined, lastName: v.lastName },
          }),
        );
      }}
    >
      <Field id="storeName" label="Store name" required minLength={3} />
      <p className="text-xs text-muted-foreground">Use your legal name exactly as it is on your BVN.</p>
      <Field id="firstName" label="First name" required autoComplete="given-name" />
      <Field id="middleName" label="Middle name (optional)" autoComplete="additional-name" />
      <Field id="lastName" label="Last name" required autoComplete="family-name" />
      <ErrorAlert message={error} />
      <Button type="submit" disabled={busy}>
        Create store
      </Button>
    </form>
  );
}

function VerifyPhone({ currentPhone }: { currentPhone: string }) {
  const { error, busy, run } = useSubmit();
  const [sent, setSent] = useState(false);
  if (!sent) {
    return (
      <form
        className="grid gap-4"
        onSubmit={async (e) => {
          e.preventDefault();
          const { phone } = formValues(e.currentTarget);
          if (await run(() => api.POST("/api/v1/me/phone/code", { body: { phone } }))) setSent(true);
        }}
      >
        <Field id="phone" label="Phone number" type="tel" defaultValue={currentPhone} required />
        <ErrorAlert message={error} />
        <Button type="submit" disabled={busy}>
          Text me a code
        </Button>
      </form>
    );
  }
  return (
    <form
      className="grid gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        const { code } = formValues(e.currentTarget);
        void run(() => api.POST("/api/v1/me/phone/verify", { body: { code } }));
      }}
    >
      <Field id="code" label="Code from the SMS" inputMode="numeric" pattern="\d{6}" maxLength={6} autoComplete="one-time-code" required />
      <ErrorAlert message={error} />
      <Button type="submit" disabled={busy}>
        Verify phone
      </Button>
      <Button type="button" variant="ghost" onClick={() => setSent(false)}>
        Change number
      </Button>
    </form>
  );
}

function SubmitKyc({ rejectedReason }: { rejectedReason?: string | null }) {
  const { error, busy, run } = useSubmit();
  return (
    <form
      className="grid gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        const v = formValues(e.currentTarget);
        void run(() => api.POST("/api/v1/vendor/kyc", { body: { bvn: v.bvn, dateOfBirth: v.dateOfBirth } }));
      }}
    >
      <ErrorAlert message={rejectedReason ?? null} />
      <Field id="bvn" label="BVN" inputMode="numeric" pattern="\d{11}" maxLength={11} required hint="11 digits. Dial *565*0# to get yours. We store it encrypted." />
      <Field id="dateOfBirth" label="Date of birth" type="date" required />
      <ErrorAlert message={error} />
      <Button type="submit" disabled={busy}>
        Verify identity
      </Button>
    </form>
  );
}

function SetBankAccount() {
  const banks = useBanks();
  const { error, busy, run } = useSubmit();
  return (
    <form
      className="grid gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        const v = formValues(e.currentTarget);
        void run(() => api.POST("/api/v1/vendor/bank-account", { body: { bankCode: v.bankCode, accountNumber: v.accountNumber } }));
      }}
    >
      <div className="grid gap-1.5">
        <Label htmlFor="bankCode">Bank</Label>
        <select id="bankCode" name="bankCode" required className="h-8 rounded-lg border border-input bg-background px-2.5 text-sm">
          <option value="">Choose your bank</option>
          {banks.data?.map((b) => (
            <option key={b.code} value={b.code}>
              {b.name}
            </option>
          ))}
        </select>
      </div>
      <Field id="accountNumber" label="Account number" inputMode="numeric" pattern="\d{10}" maxLength={10} required hint="The account must be in your verified name." />
      <ErrorAlert message={error} />
      <Button type="submit" disabled={busy}>
        Save payout account
      </Button>
    </form>
  );
}
