"use client";

import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { PageTitle } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { useAdminChat } from "@/lib/api/admin";
import { describe } from "@/lib/api/client";
import { AdminMessages } from "../messages";

export function WholeChat({ id }: { id: string }) {
  const chat = useAdminChat(id);
  if (chat.isPending) return <PageLoading />;
  if (chat.isError) return <p className="text-destructive">{describe(chat.error)}</p>;
  const c = chat.data;
  return (
    <div className="grid animate-rise gap-6">
      <Link href="/admin/chats" className="flex w-fit items-center gap-1.5 text-sm font-semibold text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> Flagged chats
      </Link>
      <PageTitle title={`${c.buyerName} and ${c.storeName}`}>
        About {c.title}. These are private messages: opening them is written to the audit log.
      </PageTitle>
      <AdminMessages chat={c} />
    </div>
  );
}
