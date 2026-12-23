"use client";

import { MessageCircle } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert } from "@/components/form";
import { Button, buttonVariants } from "@/components/ui/button";
import { api, describe } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/auth-provider";

/** Opens the conversation about a listing (buyer) or an order (either side). */
export function MessageButton({ listingId, orderId, label, className }: { listingId?: string; orderId?: string; label: string; className?: string }) {
  const { session } = useAuth();
  const router = useRouter();
  const path = usePathname();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  if (!session) {
    return (
      <Link href={`/login?next=${encodeURIComponent(path)}`} className={buttonVariants({ variant: "outline", className })}>
        <MessageCircle data-icon="inline-start" /> {label}
      </Link>
    );
  }
  return (
    <>
      <Button
        variant="outline"
        className={className}
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          setError(null);
          const { data, error } = await api.POST("/api/v1/conversations", { body: { listingId, orderId } });
          if (data) return router.push(`/messages/${data.id}`);
          setBusy(false);
          setError(describe(error));
        }}
      >
        <MessageCircle data-icon="inline-start" /> {label}
      </Button>
      <ErrorAlert message={error} />
    </>
  );
}
