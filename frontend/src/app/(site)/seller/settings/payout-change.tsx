"use client";

import { useQueryClient } from "@tanstack/react-query";
import { ArrowRightLeft, Clock, Hash, Mail, X } from "lucide-react";
import { useState } from "react";
import { CodeInput, ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { keys, useBanks } from "@/lib/api/queries";
import { when, type Schemas } from "@/lib/format";

/** New account → emailed code → Kova's review. The current account is used until it's approved. */
export function PayoutChange({ bank }: { bank: Schemas["BankAccountView"] }) {
  const queryClient = useQueryClient();
  const banks = useBanks();
  const [step, setStep] = useState<"closed" | "account" | "code">("closed");
  const [account, setAccount] = useState({ bankCode: "", accountNumber: "" });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const last = bank.lastChange;

  async function run<T>(call: Promise<{ data?: T; error?: unknown; response: Response }>, then: (data?: T) => void) {
    setBusy(true);
    setError(null);
    const { data, error, response } = await call;
    setBusy(false);
    if (!response.ok) return setError(describe(error));
    then(data);
  }
  const updated = (profile?: Schemas["ProfileResponse"]) => {
    if (profile) queryClient.setQueryData(keys.vendorProfile, profile);
    setStep("closed");
  };

  if (last?.status === "PENDING") {
    return (
      <div className="grid gap-3 rounded-2xl bg-sun/40 p-4">
        <p className="flex items-center gap-2 font-semibold">
          <Clock className="size-4" aria-hidden /> Change to {last.bankName} {last.accountNumber} is being reviewed
        </p>
        <p className="text-sm">
          Asked for {when(last.requestedAt)}. Until we approve it, withdrawals go to the account above. Wasn&apos;t you? Cancel it and change your password.
        </p>
        <ErrorAlert message={error} />
        <Button variant="outline" size="sm" className="justify-self-start" disabled={busy} onClick={() => run(api.DELETE("/api/v1/vendor/bank-account/change"), updated)}>
          <X data-icon="inline-start" /> Cancel the change
        </Button>
      </div>
    );
  }

  return (
    <div className="grid gap-3">
      {last?.status === "REJECTED" && step === "closed" ? (
        <p className="rounded-2xl bg-muted px-4 py-3 text-sm">
          Your change to {last.bankName} {last.accountNumber} wasn&apos;t approved: {last.rejectReason}
        </p>
      ) : null}
      {step === "closed" ? (
        <Button variant="outline" size="sm" className="justify-self-start" onClick={() => setStep("account")}>
          <ArrowRightLeft data-icon="inline-start" /> Change account
        </Button>
      ) : null}
      {step === "account" ? (
        <form
          className="grid animate-rise gap-4 rounded-2xl border-2 border-primary/20 p-4"
          onSubmit={(e) => {
            e.preventDefault();
            const v = formValues(e.currentTarget);
            setAccount({ bankCode: v.bankCode, accountNumber: v.accountNumber });
            void run(api.POST("/api/v1/vendor/bank-account/change-code"), () => setStep("code"));
          }}
        >
          <p className="text-sm text-muted-foreground">We&apos;ll email you a code, then our team checks the new account before any money goes there.</p>
          <div className="grid gap-2">
            <Label htmlFor="bankCode" className="text-sm font-semibold">
              New bank
            </Label>
            <Select key={banks.data ? "loaded" : "loading"} id="bankCode" name="bankCode" defaultValue={account.bankCode} required>
              <option value="">Choose your bank</option>
              {banks.data?.map((b) => (
                <option key={b.code} value={b.code}>
                  {b.name}
                </option>
              ))}
            </Select>
          </div>
          <Field id="accountNumber" label="New account number" inputMode="numeric" pattern="\d{10}" maxLength={10} icon={Hash} defaultValue={account.accountNumber} required hint="The account must be in your verified name." />
          <ErrorAlert message={error} />
          <div className="flex gap-2">
            <SubmitButton busy={busy} icon={Mail} className="w-auto">
              Email me a code
            </SubmitButton>
            <Button type="button" variant="ghost" onClick={() => setStep("closed")}>
              Not now
            </Button>
          </div>
        </form>
      ) : null}
      {step === "code" ? (
        <form
          className="grid animate-rise gap-4 rounded-2xl border-2 border-primary/20 p-4"
          onSubmit={(e) => {
            e.preventDefault();
            void run(api.POST("/api/v1/vendor/bank-account/change", { body: { ...account, code: formValues(e.currentTarget).code } }), updated);
          }}
        >
          <p>
            We emailed you a code. Enter it to ask for {banks.data?.find((b) => b.code === account.bankCode)?.name} ending{" "}
            <span className="font-bold">{account.accountNumber.slice(-4)}</span>.
          </p>
          <CodeInput />
          <ErrorAlert message={error} />
          <div className="flex gap-2">
            <SubmitButton busy={busy} className="w-auto">
              Send for review
            </SubmitButton>
            <Button type="button" variant="ghost" onClick={() => { setError(null); setStep("account"); }}>
              Back
            </Button>
          </div>
        </form>
      ) : null}
    </div>
  );
}
