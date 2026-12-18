"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Gavel, Store, UserRound } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert, SubmitButton, formValues } from "@/components/form";
import { Card, Facts, PageTitle, Pill } from "@/components/market/bits";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { disputeReason, naira, when, type Schemas } from "@/lib/format";

type Resolution = Schemas["ResolveRequest"]["resolution"];

export function ResolveDispute({ id }: { id: string }) {
  const queryClient = useQueryClient();
  const [choice, setChoice] = useState<Resolution | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const q = useQuery({
    queryKey: ["admin", "dispute", id],
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/admin/disputes/{id}", { params: { path: { id } } });
      if (error) throw error;
      return data;
    },
  });
  if (q.isLoading || !q.data) return <PageLoading />;
  const { dispute: d, buyerDisputesLost, sellerDisputesLost } = q.data;
  const side = (s: string) => d.photos.filter((p) => p.side === s);

  async function resolve(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!choice) return setError("Pick an outcome.");
    setBusy(true);
    setError(null);
    const { data, error } = await api.POST("/api/v1/admin/disputes/{id}/resolve", {
      params: { path: { id } },
      body: { resolution: choice, note: formValues(e.currentTarget).note },
    });
    setBusy(false);
    if (error || !data) return setError(describe(error));
    queryClient.setQueryData(["admin", "dispute", id], data);
    void queryClient.invalidateQueries({ queryKey: ["admin", "disputes"] });
  }

  return (
    <div className="grid animate-rise gap-6">
      <Link href="/admin/disputes" className="flex w-fit items-center gap-1.5 text-sm font-semibold text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> Disputes
      </Link>
      <PageTitle title={d.title}>
        {d.ref} · order {d.orderRef} · {naira(d.priceKobo)}
      </PageTitle>
      <div className="grid gap-4 md:grid-cols-2">
        <Card className="grid content-start gap-3">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <UserRound className="size-5 text-leaf" aria-hidden /> Buyer
            {buyerDisputesLost ? <Pill tone="danger">Lost {buyerDisputesLost} before</Pill> : null}
          </h2>
          <Facts rows={[["Reason", disputeReason[d.reason]], ["Opened", when(d.createdAt)]]} />
          <p className="rounded-2xl bg-muted px-4 py-3 whitespace-pre-line">{d.buyerNote}</p>
          <Photos photos={side("BUYER")} />
        </Card>
        <Card className="grid content-start gap-3">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Store className="size-5 text-leaf" aria-hidden /> Seller
            {sellerDisputesLost ? <Pill tone="danger">Lost {sellerDisputesLost} before</Pill> : null}
          </h2>
          {d.sellerNote ? (
            <>
              <Facts rows={[["Responded", when(d.sellerRespondedAt)]]} />
              <p className="rounded-2xl bg-muted px-4 py-3 whitespace-pre-line">{d.sellerNote}</p>
            </>
          ) : (
            <p className="text-muted-foreground">{d.status === "AWAITING_SELLER" ? `Has until ${when(d.respondBy)} to respond.` : "Didn't respond in time."}</p>
          )}
          <Photos photos={side("SELLER")} />
        </Card>
      </div>

      {d.status === "RESOLVED" ? (
        <Card className="grid gap-2 bg-forest text-white">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Gavel className="size-5 text-sun" aria-hidden /> {d.resolution === "REFUNDED_TO_BUYER" ? "Refunded to the buyer" : "Released to the seller"}
          </h2>
          <p className="text-white/80">{d.resolutionNote}</p>
          <p className="text-sm text-white/60">{when(d.resolvedAt)}</p>
        </Card>
      ) : (
        <Card className="grid gap-4">
          <h2 className="flex items-center gap-2 text-lg font-bold">
            <Gavel className="size-5 text-leaf" aria-hidden /> Decide
          </h2>
          <form onSubmit={resolve} className="grid gap-4">
            <div className="grid gap-2 sm:grid-cols-2">
              {(
                [
                  ["REFUNDED_TO_BUYER", "Refund the buyer", `${naira(d.priceKobo)} goes back to the buyer.`],
                  ["RELEASED_TO_SELLER", "Release to the seller", `${naira(d.priceKobo)} goes to the seller's wallet.`],
                ] as [Resolution, string, string][]
              ).map(([value, title, body]) => (
                <button
                  key={value}
                  type="button"
                  onClick={() => setChoice(value)}
                  aria-pressed={choice === value}
                  className={cn("grid gap-1 rounded-2xl border-2 p-4 text-left transition-colors", choice === value ? "border-primary bg-mint/50" : "border-border hover:border-input")}
                >
                  <span className="font-bold">{title}</span>
                  <span className="text-sm text-muted-foreground">{body}</span>
                </button>
              ))}
            </div>
            <div className="grid gap-2">
              <Label htmlFor="note" className="text-sm font-semibold">
                Reason (both sides see it)
              </Label>
              <Textarea id="note" name="note" required maxLength={2000} />
            </div>
            <ErrorAlert message={error} />
            <SubmitButton busy={busy} icon={Gavel} className="sm:w-auto sm:justify-self-start" disabled={busy || !choice}>
              Confirm decision
            </SubmitButton>
          </form>
        </Card>
      )}
    </div>
  );
}

function Photos({ photos }: { photos: Schemas["EvidenceView"][] }) {
  if (!photos.length) return <p className="text-sm text-muted-foreground">No photos.</p>;
  return (
    <div className="flex flex-wrap gap-2">
      {photos.map((p) => (
        <a key={p.id} href={p.url} target="_blank" rel="noreferrer">
          <Photo src={p.url} alt="Evidence" className="size-24 rounded-xl" />
        </a>
      ))}
    </div>
  );
}
