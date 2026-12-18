"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ExternalLink, MessageSquareReply, ShieldCheck } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { ErrorAlert, SubmitButton, formValues } from "@/components/form";
import { Card, Empty, Facts, PageTitle, Pill } from "@/components/market/bits";
import { EvidenceUploader } from "@/components/market/evidence-uploader";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { sellerKeys } from "@/lib/api/seller";
import { disputeReason, naira, relative, when, type Schemas } from "@/lib/format";
import { SellerOnly } from "@/components/gates";

type Dispute = Schemas["DisputeView"];

function SellerDisputesContent() {
  const disputes = useQuery({
    queryKey: sellerKeys.disputes,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/vendor/disputes");
      if (error) throw error;
      return data;
    },
  });
  if (disputes.isLoading) return <PageLoading />;
  const items = disputes.data ?? [];
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Disputes">When a buyer reports a problem, tell your side within 48 hours. Kova reviews both sides and decides.</PageTitle>
      {items.length ? (
        items.map((d) => <DisputeCard key={d.id} dispute={d} />)
      ) : (
        <Empty icon={ShieldCheck} title="No disputes">
          Clear photos and honest descriptions keep it this way.
        </Empty>
      )}
    </div>
  );
}

function DisputeCard({ dispute: d }: { dispute: Dispute }) {
  const queryClient = useQueryClient();
  const [keys, setKeys] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const canRespond = d.status === "AWAITING_SELLER" && new Date(d.respondBy) > new Date();

  async function respond(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { error } = await api.POST("/api/v1/vendor/disputes/{id}/response", {
      params: { path: { id: d.id } },
      body: { note: formValues(e.currentTarget).note, photoKeys: keys },
    });
    setBusy(false);
    if (error) return setError(describe(error));
    void queryClient.invalidateQueries({ queryKey: sellerKeys.disputes });
  }

  return (
    <Card className="grid gap-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="grid gap-1">
          <h2 className="text-lg font-bold">{d.title}</h2>
          <span className="text-sm text-muted-foreground">
            {d.ref} · order {d.orderRef} · {naira(d.priceKobo)}
          </span>
        </div>
        <Pill tone={d.status === "RESOLVED" ? (d.resolution === "RELEASED_TO_SELLER" ? "mint" : "danger") : "sun"}>
          {d.status === "AWAITING_SELLER"
            ? `Respond ${relative(d.respondBy)}`
            : d.status === "AWAITING_ADMIN"
              ? "Kova is reviewing"
              : d.resolution === "RELEASED_TO_SELLER"
                ? "Paid to you"
                : "Buyer refunded"}
        </Pill>
      </div>
      <Facts rows={[["Buyer says", disputeReason[d.reason]], ["Opened", when(d.createdAt)]]} />
      <p className="rounded-2xl bg-muted px-4 py-3 whitespace-pre-line">&ldquo;{d.buyerNote}&rdquo;</p>
      {d.photos.length ? (
        <div className="flex flex-wrap gap-2">
          {d.photos.map((p) => (
            <a key={p.id} href={p.url} target="_blank" rel="noreferrer" title={p.side === "BUYER" ? "Buyer's photo" : "Your photo"}>
              <Photo src={p.url} alt="" className="size-20 rounded-xl" />
            </a>
          ))}
        </div>
      ) : null}
      {d.sellerNote ? (
        <div className="rounded-2xl bg-mint/60 px-4 py-3">
          <span className="text-xs font-bold text-muted-foreground uppercase">Your response</span>
          <p className="whitespace-pre-line">{d.sellerNote}</p>
        </div>
      ) : null}
      {d.resolutionNote ? (
        <div className="rounded-2xl bg-forest px-4 py-3 text-white">
          <span className="text-xs font-bold text-white/60 uppercase">Kova&apos;s decision</span>
          <p className="whitespace-pre-line">{d.resolutionNote}</p>
        </div>
      ) : null}

      {canRespond ? (
        <form onSubmit={respond} className="grid gap-3 border-t border-border pt-4">
          <div className="grid gap-2">
            <Label htmlFor={`note-${d.id}`} className="text-sm font-semibold">
              Your side
            </Label>
            <Textarea id={`note-${d.id}`} name="note" required maxLength={2000} placeholder="What you sent, when, and any proof: courier receipt, packing photos." />
          </div>
          <EvidenceUploader orderId={d.orderId} onChange={setKeys} onError={setError} />
          <ErrorAlert message={error} />
          <SubmitButton busy={busy} icon={MessageSquareReply} className="sm:w-auto sm:justify-self-start">
            Send response
          </SubmitButton>
        </form>
      ) : null}
      <Link href={`/seller/orders/${d.orderId}`} className={buttonVariants({ variant: "ghost", size: "sm", className: "justify-self-start" })}>
        <ExternalLink data-icon="inline-start" /> View order
      </Link>
    </Card>
  );
}

export default function SellerDisputes() {
  return (
    <SellerOnly>
      <SellerDisputesContent />
    </SellerOnly>
  );
}
