"use client";

import { useQuery } from "@tanstack/react-query";
import { ArrowLeft, Download, FileText, FileWarning } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { Empty } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { buttonVariants } from "@/components/ui/button";
import { api } from "@/lib/api/client";

/**
 * The receipt is made on request (never stored). It is fetched with the signed-in session, then
 * shown and offered as a download from memory.
 */
export function Receipt({ id }: { id: string }) {
  const router = useRouter();
  const pdf = useQuery({
    queryKey: ["receipt", id],
    staleTime: Infinity,
    gcTime: 0,
    queryFn: async () => {
      const { data, response } = await api.GET("/api/v1/orders/{id}/receipt", { params: { path: { id } }, parseAs: "blob" });
      if (!response.ok || !data) return null;
      const name = /filename="?([^";]+)"?/.exec(response.headers.get("content-disposition") ?? "")?.[1] ?? "kova-receipt.pdf";
      return { url: URL.createObjectURL(data as Blob), name };
    },
  });
  useEffect(() => () => (pdf.data ? URL.revokeObjectURL(pdf.data.url) : undefined), [pdf.data]);

  if (pdf.isLoading) return <PageLoading />;
  return (
    <div className="mx-auto grid max-w-4xl animate-rise gap-5 px-4 py-8 sm:px-6">
      <button type="button" onClick={() => (history.length > 1 ? router.back() : router.push(`/orders/${id}`))} className="flex w-fit items-center gap-1.5 text-sm font-semibold text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> Back
      </button>
      {pdf.data ? (
        <>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h1 className="flex items-center gap-2 text-[26px] font-bold">
              <FileText className="size-6 text-leaf" aria-hidden /> Receipt
            </h1>
            <a href={pdf.data.url} download={pdf.data.name} className={buttonVariants()}>
              <Download data-icon="inline-start" /> Download PDF
            </a>
          </div>
          <iframe src={pdf.data.url} title="Receipt" className="h-[75vh] w-full rounded-3xl bg-card ring-1 ring-black/5" />
        </>
      ) : (
        <Empty icon={FileWarning} title="No receipt for this order">
          A receipt is available once the order has been paid.
        </Empty>
      )}
    </div>
  );
}
