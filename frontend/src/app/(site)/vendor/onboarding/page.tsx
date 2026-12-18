"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Check, Fingerprint, Hash, Landmark, Loader2, Lock, PartyPopper, Plus, Store } from "lucide-react";
import Link from "next/link";
import { useState, type ReactNode } from "react";
import { cn } from "cn";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { api, describe } from "@/lib/api/client";
import { keys, useBanks, useMe, useVendorProfile } from "@/lib/api/queries";

/**
 * Seller onboarding, one step at a time: store → identity (BVN) → payout account.
 * Each step unlocks the next; the API enforces the same order.
 */
export default function VendorOnboardingPage() {
  return (
    <RequireAuth loginPath="/vendor/login">
      <Onboarding />
    </RequireAuth>
  );
}

type StepState = "done" | "active" | "waiting" | "locked";

function Onboarding() {
  const me = useMe();
  const isVendor = me.data?.roles.includes("VENDOR") ?? false;
  const profile = useVendorProfile(isVendor);

  if (me.isLoading || (isVendor && profile.isLoading)) return <PageLoading />;
  if (!isVendor) {
    return (
      <p className="mx-auto max-w-2xl px-4 py-16 text-lg sm:px-6">
        This page is for sellers. Use &ldquo;Become a seller&rdquo; on your account page.
      </p>
    );
  }

  const store = profile.data;
  const kyc = store?.kyc.status;
  const bank = store?.bankAccount.status;
  const states: StepState[] = [
    store ? "done" : "active",
    !store ? "locked" : kyc === "VERIFIED" ? "done" : kyc === "PENDING" ? "waiting" : "active",
    kyc !== "VERIFIED" ? "locked" : bank === "VERIFIED" ? "done" : "active",
  ];
  const done = states.filter((s) => s === "done").length;
  const legalName = store ? [store.firstName, store.middleName, store.lastName].filter(Boolean).join(" ") : "";

  return (
    <div className="mx-auto grid max-w-2xl gap-8 px-4 py-10 sm:px-6">
      <header className="grid animate-rise gap-4">
        <h1 className="text-[32px] font-bold sm:text-[40px]">{store ? store.storeName : "Set up your store"}</h1>
        <div className="grid gap-2">
          <div className="h-2.5 overflow-hidden rounded-full bg-mint">
            <div className="h-full rounded-full bg-leaf transition-[width] duration-700" style={{ width: `${(done / 3) * 100}%` }} />
          </div>
          <p className="text-sm text-muted-foreground">{done === 3 ? "All done" : `${done} of 3 done`}</p>
        </div>
      </header>

      {done === 3 ? (
        <section className="flex animate-rise flex-wrap items-center gap-4 rounded-3xl bg-forest p-6 text-white">
          <span className="grid size-12 shrink-0 place-items-center rounded-2xl bg-sun text-forest">
            <PartyPopper className="size-6" />
          </span>
          <div>
            <h2 className="text-xl font-bold">You&apos;re ready to sell</h2>
            <p className="text-white/75">Your store is verified and your payouts are set up.</p>
          </div>
          <Link href="/seller/listings/new" className={buttonVariants({ variant: "sun", className: "w-full sm:ml-auto sm:w-auto" })}>
            <Plus data-icon="inline-start" /> List your first item
          </Link>
        </section>
      ) : null}

      <ol className="grid gap-3">
        <Step n={1} state={states[0]} title="Your store" summary={store ? `Legal name: ${legalName}` : "Name your store and add your legal name."}>
          <CreateStore />
        </Step>
        <Step
          n={2}
          state={states[1]}
          title="Verify your identity"
          summary={
            kyc === "VERIFIED"
              ? `BVN ending ${store?.kyc.bvnLast4} verified`
              : kyc === "PENDING"
                ? "Checking your BVN. This page updates by itself."
                : "Your BVN confirms you are who you say you are."
          }
        >
          <SubmitKyc rejectedReason={kyc === "REJECTED" ? store?.kyc.failureReason : null} />
        </Step>
        <Step
          n={3}
          state={states[2]}
          title="Payout account"
          summary={
            bank === "VERIFIED"
              ? `${store?.bankAccount.accountName} · ${store?.bankAccount.bankName} ${store?.bankAccount.accountNumber}`
              : "Where your money goes when buyers confirm delivery."
          }
        >
          <SetBankAccount />
        </Step>
      </ol>
    </div>
  );
}

function Step({ n, state, title, summary, children }: { n: number; state: StepState; title: string; summary: string; children: ReactNode }) {
  return (
    <li
      className={cn(
        "grid gap-5 rounded-3xl bg-card p-5 ring-1 ring-black/5 transition-opacity sm:p-6",
        state === "locked" && "opacity-55",
        state === "active" && "ring-2 ring-primary/30",
      )}
    >
      <div className="flex items-start gap-4">
        <span
          className={cn(
            "grid size-10 shrink-0 place-items-center rounded-full font-display font-bold",
            state === "done" && "animate-pop bg-leaf text-white",
            state === "active" && "bg-sun text-forest",
            state === "waiting" && "bg-mint text-forest",
            state === "locked" && "bg-muted text-muted-foreground",
          )}
        >
          {state === "done" ? (
            <Check className="size-5" strokeWidth={3} />
          ) : state === "waiting" ? (
            <Loader2 className="size-5 animate-spin" />
          ) : state === "locked" ? (
            <Lock className="size-4" />
          ) : (
            n
          )}
        </span>
        <div className="grid min-w-0 gap-1 pt-1">
          <h2 className="font-sans text-lg font-bold tracking-normal">{title}</h2>
          <p className="text-muted-foreground">{summary}</p>
        </div>
      </div>
      {state === "active" ? <div className="animate-rise">{children}</div> : null}
    </li>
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
      <Field id="storeName" label="Store name" icon={Store} required minLength={3} placeholder="Amaka Thrifts" />
      <p className="rounded-xl bg-mint px-4 py-3 text-sm text-forest">Use your legal name exactly as it is on your BVN.</p>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="firstName" label="First name" required autoComplete="given-name" />
        <Field id="lastName" label="Last name" required autoComplete="family-name" />
      </div>
      <Field id="middleName" label="Middle name (optional)" autoComplete="additional-name" />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={Store}>
        Create store
      </SubmitButton>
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
      <Field id="bvn" label="BVN" inputMode="numeric" pattern="\d{11}" maxLength={11} icon={Fingerprint} required hint="11 digits. Dial *565*0# to get yours. We store it encrypted." />
      <Field id="dateOfBirth" label="Date of birth" type="date" required />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={Fingerprint}>
        Verify identity
      </SubmitButton>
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
      <div className="grid gap-2">
        <Label htmlFor="bankCode" className="text-sm font-semibold">
          Bank
        </Label>
        <select
          id="bankCode"
          name="bankCode"
          required
          className="h-12 rounded-xl border border-input bg-card px-4 text-base outline-none focus-visible:border-primary focus-visible:ring-4 focus-visible:ring-primary/15"
        >
          <option value="">Choose your bank</option>
          {banks.data?.map((b) => (
            <option key={b.code} value={b.code}>
              {b.name}
            </option>
          ))}
        </select>
      </div>
      <Field id="accountNumber" label="Account number" inputMode="numeric" pattern="\d{10}" maxLength={10} icon={Hash} required hint="The account must be in your verified name." />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} icon={Landmark}>
        Save payout account
      </SubmitButton>
    </form>
  );
}
