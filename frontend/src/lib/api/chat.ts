"use client";

import { Client } from "@stomp/stompjs";
import { useInfiniteQuery, useQuery, useQueryClient, type InfiniteData } from "@tanstack/react-query";
import { useEffect } from "react";
import { api } from "./client";
import { useAuth } from "@/lib/auth/auth-provider";
import { getSession, isExpiring, refreshSession } from "@/lib/auth/token-store";
import type { Schemas } from "@/lib/format";

export type ChatMessage = Schemas["ChatMessageView"];
type Page = Schemas["ChatMessagePage"];

export const chatKeys = {
  all: ["chat"] as const,
  list: ["chat", "list"] as const,
  unread: ["chat", "unread"] as const,
  one: (id: string) => ["chat", "one", id] as const,
  messages: (id: string) => ["chat", "messages", id] as const,
};

export function useUnreadChats(enabled = true) {
  return useQuery({
    queryKey: chatKeys.unread,
    enabled,
    refetchInterval: 60_000, // in case the live connection is down
    queryFn: async () => {
      const { data, error } = await api.GET("/api/v1/conversations/unread-count");
      if (error) throw error;
      return data.conversations;
    },
  });
}

export function useConversations() {
  return useInfiniteQuery({
    queryKey: chatKeys.list,
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.GET("/api/v1/conversations", { params: { query: { cursor: pageParam } } });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}

export function useConversation(id: string) {
  return useQuery({
    queryKey: chatKeys.one(id),
    queryFn: async () => {
      const { data, response, error } = await api.GET("/api/v1/conversations/{id}", { params: { path: { id } } });
      if (response.status === 404 || response.status === 400) return null;
      if (error) throw error;
      return data;
    },
  });
}

/** Newest first; "next page" goes back in time. */
export function useMessages(id: string) {
  return useInfiniteQuery({
    queryKey: chatKeys.messages(id),
    initialPageParam: undefined as string | undefined,
    staleTime: 0,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.GET("/api/v1/conversations/{id}/messages", { params: { path: { id }, query: { cursor: pageParam } } });
      if (error) throw error;
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}

/** Puts a message at the top of the cached conversation, unless it is there already (sent here and pushed back). */
export function withMessage(old: InfiniteData<Page, string | undefined> | undefined, m: ChatMessage) {
  if (!old?.pages.length || old.pages.some((p) => p.items.some((x) => x.id === m.id))) return old;
  const [first, ...rest] = old.pages;
  return { ...old, pages: [{ ...first, items: [m, ...first.items] }, ...rest] };
}

type Update = { conversationId: string; message: ChatMessage | null };

/**
 * One live connection per tab while signed in. The server only pushes; sending is a normal API call.
 * The token goes in the CONNECT frame and the server hangs up when it expires, so every (re)connect
 * asks for a fresh one. After a gap, everything about chat is loaded again.
 */
export function useChatConnection() {
  const { session } = useAuth();
  const signedIn = !!session;
  const queryClient = useQueryClient();
  useEffect(() => {
    if (!signedIn) return;
    const url = process.env.NEXT_PUBLIC_KOVA_WS_URL ?? `${window.location.origin.replace(/^http/, "ws")}/ws`;
    let connectedBefore = false;
    const client = new Client({
      brokerURL: url,
      reconnectDelay: 3_000,
      maxReconnectDelay: 60_000,
      reconnectTimeMode: 1, // wait twice as long after each failure
      heartbeatIncoming: 20_000,
      heartbeatOutgoing: 20_000,
      beforeConnect: async () => {
        const now = getSession();
        const fresh = now && !isExpiring(now) ? now : await refreshSession();
        if (fresh) client.connectHeaders = { Authorization: `Bearer ${fresh.accessToken}` };
        else void client.deactivate();
      },
      onConnect: () => {
        client.subscribe("/user/queue/chat", (frame) => {
          const update = JSON.parse(frame.body) as Update;
          if (update.message) {
            const m = update.message;
            queryClient.setQueryData<InfiniteData<Page, string | undefined>>(chatKeys.messages(update.conversationId), (old) => withMessage(old, m));
          }
          void queryClient.invalidateQueries({ queryKey: chatKeys.list });
          void queryClient.invalidateQueries({ queryKey: chatKeys.unread });
        });
        if (connectedBefore) void queryClient.invalidateQueries({ queryKey: chatKeys.all });
        connectedBefore = true;
      },
    });
    client.activate();
    return () => void client.deactivate();
  }, [signedIn, queryClient]);
}
