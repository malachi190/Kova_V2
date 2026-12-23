"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Ban, Check, Flag, Plus, RotateCcw, Trash2, X } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { cn } from "cn";
import { AdminOnly } from "@/components/gates";
import { Card, Empty, PageTitle, Pill } from "@/components/market/bits";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { useBannedWords, useModeration } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { naira, relative, reportReason, type Schemas } from "@/lib/format";

const tabs = ["Reported", "Removed", "Banned words"] as const;

/** Runs one admin change, shows its error, and refreshes the moderation lists. */
function useChange() {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function run(call: Promise<{ error?: unknown }>, after?: () => void) {
    setBusy(true);
    setError(null);
    const { error } = await call;
    setBusy(false);
    if (error) return setError(describe(error));
    after?.();
    void queryClient.invalidateQueries({ queryKey: ["admin", "moderation"] });
  }
  return { busy, error, run };
}

function ModerationContent() {
  const [tab, setTab] = useState<(typeof tabs)[number]>("Reported");
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Moderation">Check what people report. A report never hides a listing by itself: you decide.</PageTitle>
      <div className="flex gap-1 overflow-x-auto">
        {tabs.map((t) => (
          <button
            key={t}
            type="button"
            aria-pressed={t === tab}
            onClick={() => setTab(t)}
            className={cn("rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap", t === tab ? "bg-mint text-forest" : "text-muted-foreground hover:bg-muted")}
          >
            {t}
          </button>
        ))}
      </div>
      {tab === "Banned words" ? <BannedWords /> : <Cases key={tab} queue={tab === "Reported" ? "REPORTED" : "TAKEN_DOWN"} />}
    </div>
  );
}

function Cases({ queue }: { queue: "REPORTED" | "TAKEN_DOWN" }) {
  const list = useModeration(queue);
  if (list.isPending) return <PageLoading />;
  if (list.isError) return <p className="text-destructive">{describe(list.error)}</p>;
  if (!list.data.length) {
    return (
      <Empty icon={Flag} title={queue === "REPORTED" ? "No open reports" : "Nothing removed"}>
        {queue === "REPORTED" ? "All clear." : "Listings an admin removes show up here."}
      </Empty>
    );
  }
  return (
    <ul className="grid gap-3">
      {list.data.map((c) => (
        <li key={c.listing.id}>
          <Case item={c} />
        </li>
      ))}
    </ul>
  );
}

function Case({ item: { listing: l, reports, takenDownAt, takenDownReason } }: { item: Schemas["ModerationCase"] }) {
  const change = useChange();
  const [removing, setRemoving] = useState(false);
  const [reason, setReason] = useState("");
  const path = { params: { path: { id: l.id } } };
  return (
    <Card className="grid gap-4">
      <div className="flex gap-4">
        <Photo src={l.photos[0]?.thumbUrl} alt="" className="size-20 shrink-0 rounded-2xl" />
        <div className="grid min-w-0 flex-1 content-start gap-1">
          {takenDownAt ? (
            <span className="font-bold">{l.title}</span>
          ) : (
            <Link href={`/listings/${l.id}`} className="font-bold hover:underline">{l.title}</Link>
          )}
          <span className="text-sm text-muted-foreground">
            {l.store.name} · {naira(l.priceKobo)} · {l.category.name}
          </span>
        </div>
      </div>
      <details className="text-sm">
        <summary className="cursor-pointer font-semibold">Description{l.photos.length > 1 ? ` and all ${l.photos.length} photos` : ""}</summary>
        <p className="mt-2 whitespace-pre-line text-foreground/85">{l.description}</p>
        {l.photos.length > 1 ? (
          <div className="mt-3 flex flex-wrap gap-2">
            {l.photos.map((p, i) => (
              <a key={p.id} href={p.url} target="_blank" rel="noreferrer" aria-label={`Open photo ${i + 1}`}>
                <Photo src={p.thumbUrl} alt="" className="size-20 rounded-2xl" />
              </a>
            ))}
          </div>
        ) : null}
      </details>
      {takenDownAt ? (
        <p className="text-sm">
          <span className="font-semibold">Removed {relative(takenDownAt)}:</span> {takenDownReason}
        </p>
      ) : null}
      {reports.length ? (
        <ul className="grid gap-2">
          {reports.map((r, i) => (
            <li key={i} className="flex flex-wrap items-baseline gap-2 text-sm">
              <Pill tone="danger">{reportReason[r.reason]}</Pill>
              <span className="min-w-0 flex-1 break-words">{r.note}</span>
              <span className="text-xs text-muted-foreground">{relative(r.createdAt)}</span>
            </li>
          ))}
        </ul>
      ) : null}
      {change.error ? <p role="alert" className="text-sm text-destructive">{change.error}</p> : null}
      {takenDownAt ? (
        <Button variant="outline" className="justify-self-start" disabled={change.busy} onClick={() => change.run(api.POST("/api/v1/admin/moderation/listings/{id}/restore", path))}>
          <RotateCcw data-icon="inline-start" /> Restore (comes back paused)
        </Button>
      ) : removing ? (
        <form
          className="grid gap-3"
          onSubmit={(e) => {
            e.preventDefault();
            void change.run(api.POST("/api/v1/admin/moderation/listings/{id}/take-down", { ...path, body: { reason } }));
          }}
        >
          <Textarea value={reason} onChange={(e) => setReason(e.target.value)} required minLength={5} maxLength={500} aria-label="Reason, shown to the seller" placeholder="Why? The seller sees this." />
          <div className="flex gap-2">
            <Button type="submit" variant="destructive" disabled={change.busy}>
              <Ban data-icon="inline-start" /> Remove listing
            </Button>
            <Button type="button" variant="ghost" onClick={() => setRemoving(false)}>
              <X data-icon="inline-start" /> Cancel
            </Button>
          </div>
        </form>
      ) : (
        <div className="flex flex-wrap gap-2">
          <Button variant="destructive" onClick={() => setRemoving(true)}>
            <Ban data-icon="inline-start" /> Remove…
          </Button>
          <Button variant="outline" disabled={change.busy} onClick={() => change.run(api.POST("/api/v1/admin/moderation/listings/{id}/dismiss", path))}>
            <Check data-icon="inline-start" /> Nothing wrong
          </Button>
        </div>
      )}
    </Card>
  );
}

function BannedWords() {
  const words = useBannedWords();
  const change = useChange();
  const [phrase, setPhrase] = useState("");
  if (words.isPending) return <PageLoading />;
  if (words.isError) return <p className="text-destructive">{describe(words.error)}</p>;
  return (
    <Card className="grid gap-4">
      <p className="text-sm text-muted-foreground">
        Sellers can&apos;t save or publish a listing that contains one of these, in any case, as whole words. Listings already live stay up.
      </p>
      <form
        className="flex flex-wrap gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void change.run(api.POST("/api/v1/admin/moderation/banned-words", { body: { phrase } }), () => setPhrase(""));
        }}
      >
        <Input value={phrase} onChange={(e) => setPhrase(e.target.value)} required minLength={2} maxLength={60} aria-label="Word or phrase" placeholder="Word or phrase" className="min-w-48 flex-1" />
        <Button type="submit" disabled={change.busy}>
          <Plus data-icon="inline-start" /> Ban it
        </Button>
      </form>
      {change.error ? <p role="alert" className="text-sm text-destructive">{change.error}</p> : null}
      <ul className="flex flex-wrap gap-2">
        {words.data.map((w) => (
          <li key={w.id} className="flex items-center gap-1 rounded-full bg-muted pl-3 text-sm font-semibold">
            {w.phrase}
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={`Allow ${w.phrase}`}
              disabled={change.busy}
              onClick={() => change.run(api.DELETE("/api/v1/admin/moderation/banned-words/{id}", { params: { path: { id: w.id } } }))}
            >
              <Trash2 />
            </Button>
          </li>
        ))}
      </ul>
    </Card>
  );
}

export default function AdminModeration() {
  return (
    <AdminOnly>
      <ModerationContent />
    </AdminOnly>
  );
}
