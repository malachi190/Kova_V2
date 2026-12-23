"use client";

import { Flag } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { Card } from "@/components/market/bits";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";
import { reportReason, type Schemas } from "@/lib/format";

type Reason = Schemas["ReportListingRequest"]["reason"];

/** "Report this listing" on the listing page. Needs an account, so one person can't flood us. */
export function ReportListing({ listingId }: { listingId: string }) {
  const { session } = useAuth();
  const [open, setOpen] = useState(false);
  const [sent, setSent] = useState(false);
  const [reason, setReason] = useState<Reason | null>(null);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const trigger = "inline-flex items-center gap-2 justify-self-start text-sm font-semibold text-muted-foreground hover:text-foreground";

  if (sent) {
    return (
      <p role="status" className="text-sm text-muted-foreground">
        Thanks, our team will take a look.
      </p>
    );
  }
  if (!session) {
    return (
      <Link href={`/login?next=${encodeURIComponent(`/listings/${listingId}`)}`} className={trigger}>
        <Flag className="size-4" aria-hidden /> Report this listing
      </Link>
    );
  }
  if (!open) {
    return (
      <button type="button" onClick={() => setOpen(true)} className={trigger}>
        <Flag className="size-4" aria-hidden /> Report this listing
      </button>
    );
  }
  return (
    <Card>
      <form
        className="grid gap-4"
        onSubmit={async (e) => {
          e.preventDefault();
          if (!reason) return setError("Pick what's wrong.");
          setBusy(true);
          setError(null);
          const { error } = await api.POST("/api/v1/listings/{id}/reports", {
            params: { path: { id: listingId } },
            body: { reason, note: note.trim() || undefined },
          });
          setBusy(false);
          if (error) return setError(describe(error));
          setSent(true);
        }}
      >
        <fieldset className="grid gap-2">
          <legend className="mb-2 font-bold">What&apos;s wrong with this listing?</legend>
          {(Object.keys(reportReason) as Reason[]).map((r) => (
            <label key={r} className="flex items-center gap-3 text-sm">
              <input type="radio" name="reason" checked={reason === r} onChange={() => setReason(r)} className="size-4 accent-forest" />
              {reportReason[r]}
            </label>
          ))}
        </fieldset>
        <Textarea value={note} onChange={(e) => setNote(e.target.value)} maxLength={1000} aria-label="Details (optional)" placeholder="Anything that helps us check (optional)" />
        <p className="text-xs text-muted-foreground">The seller isn&apos;t told who reported them.</p>
        {error ? <p role="alert" className="text-sm text-destructive">{error}</p> : null}
        <div className="flex gap-2">
          <Button type="submit" disabled={busy}>Send report</Button>
          <Button type="button" variant="ghost" onClick={() => setOpen(false)}>Cancel</Button>
        </div>
      </form>
    </Card>
  );
}
