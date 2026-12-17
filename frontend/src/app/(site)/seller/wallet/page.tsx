"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowDownLeft, ArrowUpRight, Banknote, Hourglass, Landmark, Loader2, MailCheck, Send, Wallet } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { CodeInput, ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Card, PageTitle, Pill, Stat } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { api, describe } from "@/lib/api/client";
import { sellerKeys, useWallet } from "@/lib/api/seller";
import { day, naira, when, type Schemas, type Tone } from "@/lib/format";
import { SellerOnly } from "@/components/gates";

const withdrawalStatus: Record<Schemas["WithdrawalView"]["status"], { label: string; tone: Tone }> = {
  AWAITING_APPROVAL: { label: "In review", tone: "sun" },
  QUEUED: { label: "Sending", tone: "sun" },
  PROCESSING: { label: "Sending", tone: "sun" },
  SUCCEEDED: { label: "Sent", tone: "mint" },
  FAILED: { label: "Failed", tone: "danger" },
  REJECTED: { label: "Declined", tone: "danger" },
  REVERSED: { label: "Reversed", tone: "danger" },
};

const movement: Record<Schemas["MovementView"]["type"], string> = {
  BUYER_PAID: "Buyer paid (held)",
  RELEASE: "Released to you",
  WITHDRAWAL_REQUESTED: "Withdrawal",
  WITHDRAWAL_SUCCEEDED: "Withdrawal sent",
  WITHDRAWAL_FAILED: "Withdrawal returned",
  WITHDRAWAL_REVERSED: "Withdrawal returned",
  REFUND_PRICE_ONLY: "Refunded to buyer",
  REFUND_FULL_MINUS_PROVIDER_FEE: "Refunded to buyer",
};

const balanceName: Partial<Record<Schemas["MovementView"]["balance"], string>> = {
  VENDOR_PENDING: "Held",
  VENDOR_AVAILABLE: "Available",
  WITHDRAWAL_PENDING: "Sending",
};

function WalletPageContent() {
  const wallet = useWallet();
  const statement = useQuery({
    queryKey: ["seller", "statement"],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/wallet/statement");
      if (error) throw error;
      return data.items;
    },
  });
  if (wallet.isLoading) return <PageLoading />;
  const w = wallet.data;
  if (!w) return null;

  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Wallet">Money from completed orders lands in Available. Withdraw it to your bank any time.</PageTitle>
      <div className="grid gap-3 sm:grid-cols-3">
        <Stat icon={Wallet} label="Available" value={naira(w.availableKobo)} tone="forest" hint="Yours to withdraw" />
        <Stat icon={Hourglass} label="Held by Kova" value={naira(w.pendingKobo)} tone="sun" hint="From orders not yet delivered" />
        <Stat icon={Send} label="On its way to your bank" value={naira(w.processingKobo)} hint="Withdrawals being sent" />
      </div>

      <Withdraw wallet={w} />

      <Card className="grid gap-3">
        <h2 className="text-lg font-bold">Withdrawals</h2>
        {w.withdrawals.length ? (
          <ul className="grid divide-y divide-border">
            {w.withdrawals.map((x) => (
              <li key={x.id} className="flex flex-wrap items-center justify-between gap-2 py-3">
                <div className="grid">
                  <span className="font-semibold">{naira(x.amountKobo)}</span>
                  <span className="text-sm text-muted-foreground">
                    {when(x.createdAt)} · {x.bankName} {x.accountNumber}
                  </span>
                  {x.failureReason ? <span className="text-sm text-destructive">{x.failureReason}</span> : null}
                </div>
                <Pill tone={withdrawalStatus[x.status].tone}>{withdrawalStatus[x.status].label}</Pill>
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-muted-foreground">No withdrawals yet.</p>
        )}
      </Card>

      <Card className="grid gap-3">
        <h2 className="text-lg font-bold">Statement</h2>
        {statement.data?.length ? (
          <ul className="grid divide-y divide-border">
            {statement.data.map((m, i) => (
              <li key={i} className="flex items-center gap-3 py-3">
                <span className={m.changeKobo >= 0 ? "text-leaf" : "text-muted-foreground"}>
                  {m.changeKobo >= 0 ? <ArrowDownLeft className="size-5" aria-hidden /> : <ArrowUpRight className="size-5" aria-hidden />}
                </span>
                <div className="grid flex-1">
                  <span className="font-semibold">{movement[m.type]}</span>
                  <span className="text-sm text-muted-foreground">
                    {day(m.at)} · {balanceName[m.balance] ?? m.balance}
                  </span>
                </div>
                <span className="font-display font-bold tabular-nums">
                  {m.changeKobo >= 0 ? "+" : "−"}
                  {naira(Math.abs(m.changeKobo))}
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-muted-foreground">Money movements show up here after your first sale.</p>
        )}
      </Card>
    </div>
  );
}

/** Amount → emailed code → confirm. One Idempotency-Key per attempt, so a double tap can't pay out twice. */
function Withdraw({ wallet: w }: { wallet: Schemas["WalletView"] }) {
  const queryClient = useQueryClient();
  const [step, setStep] = useState<"closed" | "amount" | "code" | "done">("closed");
  const [amount, setAmount] = useState(0);
  const [key, setKey] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<Schemas["WithdrawalView"] | null>(null);
  const open = w.withdrawals.some((x) => ["AWAITING_APPROVAL", "QUEUED", "PROCESSING"].includes(x.status));

  if (!w.payoutAccount) {
    return (
      <Card className="flex flex-wrap items-center justify-between gap-3">
        <p>Add a payout account to withdraw.</p>
        <Link href="/vendor/onboarding" className={buttonVariants()}>
          <Landmark data-icon="inline-start" /> Add payout account
        </Link>
      </Card>
    );
  }

  async function sendCode(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const typed = Number(formValues(e.currentTarget).amount.replace(/,/g, ""));
    const kobo = Math.round(typed * 100);
    if (kobo < w.minimumWithdrawalKobo) return setError(`The minimum is ${naira(w.minimumWithdrawalKobo)}.`);
    if (kobo > w.availableKobo) return setError(`You have ${naira(w.availableKobo)} available.`);
    setBusy(true);
    setError(null);
    const { error } = await api.POST("/api/v1/vendor/wallet/withdrawals/code");
    setBusy(false);
    if (error) return setError(describe(error));
    setAmount(kobo);
    setKey(crypto.randomUUID());
    setStep("code");
  }

  async function confirm(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/vendor/wallet/withdrawals", {
      params: { header: { "Idempotency-Key": key } },
      body: { amountKobo: amount, code: formValues(e.currentTarget).code },
    });
    setBusy(false);
    if (error || !data) return setError(describe(error));
    setResult(data);
    setStep("done");
    void queryClient.invalidateQueries({ queryKey: sellerKeys.wallet });
    void queryClient.invalidateQueries({ queryKey: ["seller", "statement"] });
  }

  const account = `${w.payoutAccount.bankName} ${w.payoutAccount.accountNumber} · ${w.payoutAccount.accountName}`;
  return (
    <Card className="grid gap-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="grid gap-0.5">
          <h2 className="text-lg font-bold">Withdraw</h2>
          <p className="text-sm text-muted-foreground">To {account}</p>
        </div>
        {step === "closed" ? (
          <Button onClick={() => setStep("amount")} disabled={open || w.availableKobo < w.minimumWithdrawalKobo}>
            <Banknote data-icon="inline-start" /> Withdraw
          </Button>
        ) : null}
      </div>
      {open && step === "closed" ? <p className="text-sm text-muted-foreground">You can start another withdrawal once the current one is sent.</p> : null}
      {!open && step === "closed" && w.availableKobo < w.minimumWithdrawalKobo ? (
        <p className="text-sm text-muted-foreground">You can withdraw once you have at least {naira(w.minimumWithdrawalKobo)} available.</p>
      ) : null}

      {step === "amount" ? (
        <form onSubmit={sendCode} className="grid animate-rise gap-3 sm:max-w-sm">
          <Field id="amount" label="Amount (₦)" icon={Banknote} inputMode="decimal" required autoFocus defaultValue={String(w.availableKobo / 100)} hint={`Available: ${naira(w.availableKobo)}. Over ${naira(w.approvalAboveKobo)} gets a quick review first.`} />
          <SubmitButton busy={busy} icon={MailCheck}>
            Email me a code
          </SubmitButton>
        </form>
      ) : null}

      {step === "code" ? (
        <form onSubmit={confirm} className="grid animate-rise gap-3 sm:max-w-sm">
          <p>
            We emailed you a code. Enter it to send <span className="font-bold">{naira(amount)}</span>.
          </p>
          <CodeInput label="Code" />
          <SubmitButton busy={busy} icon={Send}>
            Withdraw {naira(amount)}
          </SubmitButton>
        </form>
      ) : null}

      {step === "done" && result ? (
        <div className="flex animate-rise items-center gap-3 rounded-2xl bg-mint p-4 text-forest">
          {result.status === "AWAITING_APPROVAL" ? <Hourglass className="size-5" aria-hidden /> : <Loader2 className="size-5 animate-spin" aria-hidden />}
          <p>
            {result.status === "AWAITING_APPROVAL"
              ? `${naira(result.amountKobo)} is being reviewed by Kova, usually within a few hours.`
              : `${naira(result.amountKobo)} is on its way to your bank.`}
          </p>
          <Button variant="ghost" size="sm" className="ml-auto" onClick={() => setStep("closed")}>
            Close
          </Button>
        </div>
      ) : null}

      <ErrorAlert message={error} />
    </Card>
  );
}

export default function WalletPage() {
  return (
    <SellerOnly>
      <WalletPageContent />
    </SellerOnly>
  );
}
