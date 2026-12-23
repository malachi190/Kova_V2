"use client";

import { useQueryClient, type InfiniteData } from "@tanstack/react-query";
import { ArrowLeft, MessageCircleOff, RotateCw, SendHorizontal, ShieldCheck } from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { cn } from "cn";
import { ErrorAlert } from "@/components/form";
import { Empty } from "@/components/market/bits";
import { ChatWarning } from "@/components/market/chat-warning";
import { Photo } from "@/components/market/photo";
import { ReportPerson } from "@/components/market/report-person";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { chatKeys, useConversation, useMessages, withMessage, type ChatMessage } from "@/lib/api/chat";
import { api, describe } from "@/lib/api/client";
import { naira, when, type Schemas } from "@/lib/format";

/** A message on its way: shown at once, kept with a retry button if it fails. */
type Pending = { clientId: string; text: string; error?: string };

export function Thread({ id }: { id: string }) {
  const queryClient = useQueryClient();
  const chat = useConversation(id);
  const messages = useMessages(id);
  const [pending, setPending] = useState<Pending[]>([]);
  const box = useRef<HTMLDivElement>(null);

  const items = messages.data?.pages.flatMap((p) => p.items).reverse() ?? [];
  const last = items.at(-1);

  // Stay at the bottom as messages come in (but not when older ones are loaded above).
  useEffect(() => {
    box.current?.scrollTo({ top: box.current.scrollHeight });
  }, [last?.id, pending.length]);

  // Seen: tell the server when the newest message is theirs and this tab is in front.
  const lastId = last && !last.mine ? last.id : undefined;
  useEffect(() => {
    if (!lastId) return;
    const read = () => {
      if (document.visibilityState !== "visible") return;
      void api.POST("/api/v1/conversations/{id}/read", { params: { path: { id } } }).then(() => {
        void queryClient.invalidateQueries({ queryKey: chatKeys.unread });
        void queryClient.invalidateQueries({ queryKey: chatKeys.list });
      });
    };
    read();
    document.addEventListener("visibilitychange", read);
    return () => document.removeEventListener("visibilitychange", read);
  }, [id, lastId, queryClient]);

  /** Loads older messages above without moving what's being read. */
  async function earlier() {
    const before = box.current?.scrollHeight ?? 0;
    await messages.fetchNextPage();
    requestAnimationFrame(() => box.current?.scrollBy({ top: box.current.scrollHeight - before }));
  }

  async function send(p: Pending) {
    setPending((all) => [...all.filter((x) => x.clientId !== p.clientId), { clientId: p.clientId, text: p.text }]);
    const { data, error } = await api
      .POST("/api/v1/conversations/{id}/messages", { params: { path: { id } }, body: { clientId: p.clientId, text: p.text } })
      .catch(() => ({ data: undefined, error: { detail: "No connection. Try again." } }));
    if (!data) {
      setPending((all) => all.map((x) => (x.clientId === p.clientId ? { ...x, error: describe(error) } : x)));
      return;
    }
    queryClient.setQueryData<InfiniteData<Schemas["ChatMessagePage"], string | undefined>>(chatKeys.messages(id), (old) => withMessage(old, data));
    setPending((all) => all.filter((x) => x.clientId !== p.clientId));
    void queryClient.invalidateQueries({ queryKey: chatKeys.list });
  }

  if (chat.isPending || messages.isPending) return <PageLoading />;
  const c = chat.data;
  if (!c) {
    return (
      <Empty icon={MessageCircleOff} title="Chat not found">
        <Link href="/messages" className="font-semibold text-primary underline">
          All messages
        </Link>
      </Empty>
    );
  }
  return (
    <section aria-label={`Chat with ${c.withName}`} className="grid h-[calc(100dvh-11rem)] min-h-96 grid-rows-[auto_minmax(0,1fr)_auto] overflow-hidden rounded-3xl bg-card ring-1 ring-black/5 md:h-[calc(100dvh-8rem)]">
      <header className="flex items-center gap-3 border-b border-border p-3 sm:p-4">
        <Link href="/messages" aria-label="All messages" className="grid size-10 shrink-0 place-items-center rounded-full hover:bg-muted lg:hidden">
          <ArrowLeft className="size-5" />
        </Link>
        <Photo src={c.coverUrl} alt="" className="size-11 shrink-0 rounded-xl" />
        <div className="grid min-w-0 flex-1">
          {c.selling ? (
            <span className="truncate font-bold">{c.withName}</span>
          ) : (
            <Link href={`/stores/${c.storeId}`} className="truncate font-bold hover:underline">
              {c.withName}
            </Link>
          )}
          <Link href={`/listings/${c.listingId}`} className="truncate text-sm text-muted-foreground hover:underline">
            {c.title}
            {c.priceKobo != null ? ` · ${naira(c.priceKobo)}` : ""}
          </Link>
        </div>
      </header>

      <div ref={box} className="flex flex-col gap-2 overflow-y-auto p-4" role="log" aria-live="polite">
        {messages.hasNextPage ? (
          <Button variant="ghost" size="sm" className="self-center" disabled={messages.isFetchingNextPage} onClick={earlier}>
            Earlier messages
          </Button>
        ) : (
          <p className="mb-2 flex gap-2 self-center rounded-2xl bg-mint/60 px-4 py-3 text-sm text-forest">
            <ShieldCheck className="mt-0.5 size-4 shrink-0" aria-hidden />
            Pay only through Kova. We hold the money until the item is delivered and checked.
          </p>
        )}
        {items.map((m, i) => (
          <Bubble key={m.id} message={m} showTime={i === items.length - 1 || items[i + 1].mine !== m.mine || gap(m, items[i + 1])} />
        ))}
        {pending.map((p) => (
          <div key={p.clientId} className="grid justify-items-end gap-1">
            <p className={cn("max-w-[85%] rounded-3xl rounded-br-lg bg-forest px-4 py-2.5 break-words whitespace-pre-line text-white sm:max-w-[70%]", !p.error && "opacity-60")}>{p.text}</p>
            {p.error ? (
              <span role="alert" className="flex items-center gap-2 text-sm text-destructive">
                {p.error}
                <button type="button" onClick={() => send(p)} className="flex items-center gap-1 font-semibold underline">
                  <RotateCw className="size-3.5" aria-hidden /> Send again
                </button>
              </span>
            ) : null}
          </div>
        ))}
        <ErrorAlert message={messages.isError ? describe(messages.error) : null} />
      </div>

      <footer className="grid gap-2 border-t border-border p-3">
        <Composer onSend={(text) => send({ clientId: crypto.randomUUID(), text })} />
        <ReportPerson context="CHAT" contextId={id} label={`Report ${c.withName}`} title={`What did ${c.withName} do?`} className="px-2 text-xs" />
      </footer>
    </section>
  );
}

/** Ten quiet minutes between two messages: show the time in between. */
function gap(a: ChatMessage, b: ChatMessage) {
  return new Date(b.sentAt).getTime() - new Date(a.sentAt).getTime() > 600_000;
}

function Bubble({ message: m, showTime }: { message: ChatMessage; showTime: boolean }) {
  return (
    <div className={cn("grid gap-1", m.mine ? "justify-items-end" : "justify-items-start")}>
      <p
        className={cn(
          "max-w-[85%] rounded-3xl px-4 py-2.5 break-words whitespace-pre-line sm:max-w-[70%]",
          m.mine ? "rounded-br-lg bg-forest text-white" : "rounded-bl-lg bg-muted",
        )}
      >
        <span className="sr-only">{m.mine ? "You: " : "Them: "}</span>
        {m.text}
      </p>
      {m.flags.length ? <ChatWarning mine={m.mine} /> : null}
      {showTime ? <span className="px-2 text-xs text-muted-foreground">{when(m.sentAt)}</span> : null}
    </div>
  );
}

function Composer({ onSend }: { onSend: (text: string) => void }) {
  const [text, setText] = useState("");
  const submit = () => {
    if (!text.trim()) return;
    onSend(text.trim());
    setText("");
  };
  return (
    <form
      className="flex items-end gap-2"
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
    >
      <textarea
        value={text}
        onChange={(e) => setText(e.target.value)}
        onKeyDown={(e) => {
          // Enter sends with a keyboard; on a phone it starts a new line, and the button sends.
          if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing && window.matchMedia("(pointer: fine)").matches) {
            e.preventDefault();
            submit();
          }
        }}
        rows={1}
        maxLength={2000}
        aria-label="Message"
        placeholder="Write a message"
        className="field-sizing-content max-h-36 min-h-12 flex-1 resize-none rounded-3xl border border-input bg-background px-4 py-3 text-base outline-none placeholder:text-muted-foreground focus-visible:border-primary focus-visible:ring-4 focus-visible:ring-primary/15"
      />
      <Button type="submit" size="icon" className="size-12 rounded-full" aria-label="Send" disabled={!text.trim()}>
        <SendHorizontal />
      </Button>
    </form>
  );
}
