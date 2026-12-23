"use client";

import { MessageCircle } from "lucide-react";
import Link from "next/link";
import { cn } from "cn";
import { Empty } from "@/components/market/bits";
import { Photo } from "@/components/market/photo";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { describe } from "@/lib/api/client";
import { useConversations } from "@/lib/api/chat";
import { relative } from "@/lib/format";

/** List and open chat side by side; on a phone, one at a time. */
export function ChatsLayout({ open, children }: { open?: string; children?: React.ReactNode }) {
  return (
    <RequireAuth>
      <div className="mx-auto grid max-w-6xl gap-6 px-4 py-6 sm:px-6 lg:grid-cols-[340px_minmax(0,1fr)] lg:py-8">
        <div className={cn("grid min-w-0 grid-cols-[minmax(0,1fr)] content-start gap-4", open && "max-lg:hidden")}>
          <h1 className="text-[28px] font-bold">Messages</h1>
          <ChatList open={open} />
        </div>
        <div className={cn("min-w-0", !open && "max-lg:hidden")}>{children}</div>
      </div>
    </RequireAuth>
  );
}

function ChatList({ open }: { open?: string }) {
  const list = useConversations();
  if (list.isPending) return <PageLoading />;
  if (list.isError) return <p className="text-destructive">{describe(list.error)}</p>;
  const chats = list.data.pages.flatMap((p) => p.items);
  if (!chats.length) {
    return (
      <Empty icon={MessageCircle} title="No messages yet">
        <p className="mb-4">Have a question about something? Tap &ldquo;Message seller&rdquo; on its page.</p>
        <Link href="/search" className={buttonVariants({ variant: "outline" })}>
          Browse listings
        </Link>
      </Empty>
    );
  }
  return (
    <>
      <ul className="grid grid-cols-[minmax(0,1fr)] gap-1">
        {chats.map((c) => (
          <li key={c.id}>
            <Link
              href={`/messages/${c.id}`}
              aria-current={c.id === open ? "page" : undefined}
              className={cn("flex items-center gap-3 rounded-2xl p-3 hover:bg-muted", c.id === open && "bg-mint/60 hover:bg-mint/60")}
            >
              <Photo src={c.coverUrl} alt="" className="size-13 shrink-0 rounded-xl" />
              <span className="grid min-w-0 flex-1 gap-0.5">
                <span className="flex items-baseline justify-between gap-2">
                  <span className="truncate font-bold">{c.withName}</span>
                  <span className="shrink-0 text-xs text-muted-foreground">{relative(c.lastMessageAt)}</span>
                </span>
                <span className="truncate text-xs text-muted-foreground">
                  {c.selling ? "Buyer · " : ""}
                  {c.title}
                </span>
                <span className="flex items-center justify-between gap-2">
                  <span className={cn("truncate text-sm", c.unread ? "font-semibold" : "text-muted-foreground")}>
                    {c.lastMine ? "You: " : ""}
                    {c.lastMessage}
                  </span>
                  {c.unread ? (
                    <span aria-label={`${c.unread} unread`} className="grid h-5 min-w-5 shrink-0 place-items-center rounded-full bg-sun px-1 text-[11px] font-bold text-forest">
                      {c.unread > 9 ? "9+" : c.unread}
                    </span>
                  ) : null}
                </span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
      {list.hasNextPage ? (
        <Button variant="outline" size="sm" className="justify-self-start" disabled={list.isFetchingNextPage} onClick={() => list.fetchNextPage()}>
          Older chats
        </Button>
      ) : null}
    </>
  );
}
