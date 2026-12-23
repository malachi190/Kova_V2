"use client";

import { Flag } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";
import { personReportReason, type Schemas } from "@/lib/format";

type Reason = Schemas["ReportPersonRequest"]["reason"];

/** Report a seller, the other side of an order, a review or a chat. Opens in place; an admin decides. */
export function ReportPerson({ context, contextId, label, title, className }: {
  context: Schemas["ReportPersonRequest"]["context"];
  contextId: string;
  label: string;
  title: string;
  className?: string;
}) {
  const { session } = useAuth();
  const path = usePathname();
  const [open, setOpen] = useState(false);
  const [sent, setSent] = useState(false);
  const [reason, setReason] = useState<Reason | null>(null);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const trigger = cn("inline-flex items-center gap-2 justify-self-start text-sm font-semibold text-muted-foreground hover:text-foreground", className);

  if (sent) {
    return (
      <p role="status" className="text-sm text-muted-foreground">
        Thanks, our team will take a look.
      </p>
    );
  }
  if (!session) {
    return (
      <Link href={`/login?next=${encodeURIComponent(path)}`} className={trigger}>
        <Flag className="size-4" aria-hidden /> {label}
      </Link>
    );
  }
  if (!open) {
    return (
      <button type="button" onClick={() => setOpen(true)} className={trigger}>
        <Flag className="size-4" aria-hidden /> {label}
      </button>
    );
  }
  return (
    <form
      className="grid max-w-lg gap-4 rounded-3xl bg-card p-5 text-foreground ring-1 ring-black/5"
      onSubmit={async (e) => {
        e.preventDefault();
        if (!reason) return setError("Pick what's wrong.");
        setBusy(true);
        setError(null);
        const details = { reason, note: note.trim() || undefined };
        const { error } =
          context === "CHAT"
            ? await api.POST("/api/v1/conversations/{id}/report", { params: { path: { id: contextId } }, body: details })
            : await api.POST("/api/v1/reports", { body: { context, contextId, ...details } });
        setBusy(false);
        if (error) return setError(describe(error));
        setSent(true);
      }}
    >
      <fieldset className="grid gap-2">
        <legend className="mb-2 font-bold">{title}</legend>
        {(Object.keys(personReportReason) as Reason[]).filter((r) => r !== "LOST_DISPUTES").map((r) => (
          <label key={r} className="flex items-center gap-3 text-sm">
            <input type="radio" name="person-reason" checked={reason === r} onChange={() => setReason(r)} className="size-4 accent-forest" />
            {personReportReason[r]}
          </label>
        ))}
      </fieldset>
      <Textarea value={note} onChange={(e) => setNote(e.target.value)} maxLength={1000} aria-label="Details (optional)" placeholder="Anything that helps us check (optional)" />
      <p className="text-xs text-muted-foreground">They aren&apos;t told who reported them. Problem with an order? Report it from the order page instead, so your money stays held.</p>
      <ErrorAlert message={error} />
      <div className="flex gap-2">
        <Button type="submit" disabled={busy}>
          Send report
        </Button>
        <Button type="button" variant="ghost" onClick={() => setOpen(false)}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
