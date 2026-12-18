"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Bell, BellOff } from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { cn } from "cn";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/api/client";
import { relative } from "@/lib/format";

/** The bell: unread count (checked every 30 s), and the latest updates in a panel that marks them read. */
export function NotificationBell() {
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);

  const unread = useQuery({
    queryKey: ["notifications", "unread"],
    refetchInterval: 30_000,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/notifications/unread-count");
      if (error) throw error;
      return data.unread;
    },
  });
  const list = useQuery({
    queryKey: ["notifications", "list"],
    enabled: open,
    staleTime: 0,
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/notifications");
      if (error) throw error;
      return data;
    },
  });

  // Opening the panel marks everything read (the items keep their highlight until it closes).
  useEffect(() => {
    if (!open || !list.data?.unread) return;
    void api.POST("/api/v1/notifications/read", { body: {} }).then(() => queryClient.setQueryData(["notifications", "unread"], 0));
  }, [open, list.data?.unread, queryClient]);

  useEffect(() => {
    if (!open) return;
    const close = (e: MouseEvent | KeyboardEvent) => {
      if (e instanceof KeyboardEvent ? e.key === "Escape" : !box.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [open]);

  const count = unread.data ?? 0;
  return (
    <div ref={box} className="relative">
      <Button variant="ghost" size="icon-lg" aria-label={count ? `Notifications, ${count} unread` : "Notifications"} aria-expanded={open} onClick={() => setOpen((o) => !o)} className="relative rounded-full">
        <Bell className="size-5" />
        {count ? (
          <span className="absolute -top-0.5 -right-0.5 grid h-5 min-w-5 place-items-center rounded-full bg-sun px-1 text-[11px] font-bold text-forest ring-2 ring-background">
            {count > 9 ? "9+" : count}
          </span>
        ) : null}
      </Button>
      {open ? (
        <div className="fixed inset-x-3 top-[4.25rem] z-50 grid max-h-[70vh] animate-rise overflow-hidden rounded-3xl bg-card shadow-xl ring-1 ring-black/10 sm:absolute sm:inset-x-auto sm:top-12 sm:right-0 sm:w-96">
          <div className="border-b border-border px-5 py-3 font-display font-bold">Notifications</div>
          <div className="overflow-y-auto">
            {list.isLoading ? (
              <p className="px-5 py-6 text-muted-foreground">Loading…</p>
            ) : list.data?.items.length ? (
              <ul className="divide-y divide-border">
                {list.data.items.map((n) => (
                  <li key={n.id}>
                    <Link href={n.link} onClick={() => setOpen(false)} className={cn("grid gap-0.5 px-5 py-3 hover:bg-muted", !n.readAt && "bg-mint/40")}>
                      <span className="flex items-start justify-between gap-3">
                        <span className="font-semibold">{n.title}</span>
                        <span className="shrink-0 text-xs text-muted-foreground">{relative(n.createdAt)}</span>
                      </span>
                      <span className="line-clamp-2 text-sm text-muted-foreground">{n.body}</span>
                    </Link>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="flex items-center gap-2 px-5 py-6 text-muted-foreground">
                <BellOff className="size-4" aria-hidden /> Nothing yet. Order and payment updates show up here.
              </p>
            )}
          </div>
        </div>
      ) : null}
    </div>
  );
}
