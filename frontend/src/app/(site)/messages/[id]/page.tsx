import type { Metadata } from "next";
import { Suspense } from "react";
import { PageLoading } from "@/components/require-auth";
import { ChatsLayout } from "../chats";
import { Thread } from "./thread";

export const metadata: Metadata = { title: "Messages" };

export default function ChatPage({ params }: PageProps<"/messages/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/messages/[id]">, "params">) {
  const { id } = await params;
  return (
    <ChatsLayout open={id}>
      <Thread key={id} id={id} />
    </ChatsLayout>
  );
}
