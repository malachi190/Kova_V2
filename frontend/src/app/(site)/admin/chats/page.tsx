"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Check, Flag, MessagesSquare } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { AdminOnly } from "@/components/gates";
import { Card, Empty, PageTitle } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { useFlaggedChats } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import type { Schemas } from "@/lib/format";
import { AdminMessages } from "./messages";

function FlaggedChats() {
  const list = useFlaggedChats();
  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Chats">Messages that look like contact details or payment outside Kova. The check guesses, so read before you act.</PageTitle>
      {list.isPending ? (
        <PageLoading />
      ) : list.isError ? (
        <p className="text-destructive">{describe(list.error)}</p>
      ) : list.data.length ? (
        <ul className="grid gap-3">
          {list.data.map((c) => (
            <li key={c.id}>
              <Flagged chat={c} />
            </li>
          ))}
        </ul>
      ) : (
        <Empty icon={MessagesSquare} title="No flagged chats">
          All clear.
        </Empty>
      )}
    </div>
  );
}

function Flagged({ chat: c }: { chat: Schemas["AdminChat"] }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function review(report: boolean) {
    setBusy(true);
    setError(null);
    const { error } = await api.POST("/api/v1/admin/chats/{id}/review", { params: { path: { id: c.id } }, body: { report } });
    setBusy(false);
    if (error) return setError(describe(error));
    void queryClient.invalidateQueries({ queryKey: ["admin", "chats", "flagged"] });
    void queryClient.invalidateQueries({ queryKey: ["admin", "people"] });
  }
  return (
    <Card className="grid gap-4">
      <div className="grid gap-0.5">
        <span className="font-bold">
          {c.buyerName} and {c.storeName}
        </span>
        <Link href={`/listings/${c.listingId}`} className="text-sm text-muted-foreground hover:underline">
          About {c.title}
        </Link>
      </div>
      <AdminMessages chat={c} />
      {error ? <p role="alert" className="text-sm text-destructive">{error}</p> : null}
      <div className="flex flex-wrap gap-2">
        <Button variant="destructive" disabled={busy} onClick={() => review(true)}>
          <Flag data-icon="inline-start" /> Report the sender
        </Button>
        <Button variant="outline" disabled={busy} onClick={() => review(false)}>
          <Check data-icon="inline-start" /> Nothing wrong
        </Button>
        <Link href={`/admin/chats/${c.id}`} className={buttonVariants({ variant: "ghost" })}>
          Read the whole chat
        </Link>
      </div>
    </Card>
  );
}

export default function AdminChats() {
  return (
    <AdminOnly>
      <FlaggedChats />
    </AdminOnly>
  );
}
