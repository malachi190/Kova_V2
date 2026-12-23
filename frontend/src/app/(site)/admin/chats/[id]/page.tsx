import { Suspense } from "react";
import { AdminOnly } from "@/components/gates";
import { PageLoading } from "@/components/require-auth";
import { WholeChat } from "./whole-chat";

export default function AdminChatPage({ params }: PageProps<"/admin/chats/[id]">) {
  return (
    <Suspense fallback={<PageLoading />}>
      <Resolve params={params} />
    </Suspense>
  );
}

async function Resolve({ params }: Pick<PageProps<"/admin/chats/[id]">, "params">) {
  return (
    <AdminOnly>
      <WholeChat id={(await params).id} />
    </AdminOnly>
  );
}
