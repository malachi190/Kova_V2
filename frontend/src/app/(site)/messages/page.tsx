import { MessageCircle } from "lucide-react";
import type { Metadata } from "next";
import { Suspense } from "react";
import { Empty } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { ChatsLayout } from "./chats";

export const metadata: Metadata = { title: "Messages" };

export default function MessagesPage() {
  return (
    <Suspense fallback={<PageLoading />}>
      <ChatsLayout>
        <Empty icon={MessageCircle} title="Pick a chat">
          Keep every deal and payment on Kova, so your money stays protected.
        </Empty>
      </ChatsLayout>
    </Suspense>
  );
}
