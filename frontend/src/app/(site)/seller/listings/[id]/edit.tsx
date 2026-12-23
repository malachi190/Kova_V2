"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, ExternalLink, ImagePlus, Loader2, Pause, Rocket, Star, Trash2 } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert } from "@/components/form";
import { Card, Empty, PageTitle, Pill } from "@/components/market/bits";
import { ListingForm } from "@/components/market/listing-form";
import { Photo } from "@/components/market/photo";
import { PageLoading } from "@/components/require-auth";
import { Button, buttonVariants } from "@/components/ui/button";
import { api, describe, type Problem } from "@/lib/api/client";
import { sellerKeys } from "@/lib/api/seller";
import { listingStatus, type Schemas } from "@/lib/format";
import { checkPhoto, uploadPhoto } from "@/lib/upload";

type Listing = Schemas["ListingDetail"];
const MAX_PHOTOS = 6;

export function EditListing({ id }: { id: string }) {
  const queryClient = useQueryClient();
  const router = useRouter();
  const [error, setError] = useState<{ message: string; code?: string } | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const listing = useQuery({
    queryKey: sellerKeys.listing(id),
    queryFn: async () => {
      const { data, response } = await api.GET("/api/v1/vendor/listings/{id}", { params: { path: { id } } });
      return response.ok ? data! : null;
    },
  });

  const set = (l: Listing) => {
    queryClient.setQueryData(sellerKeys.listing(id), l);
    void queryClient.invalidateQueries({ queryKey: sellerKeys.listings });
    void queryClient.invalidateQueries({ queryKey: ["listings", "latest"] });
  };

  async function act(name: string, call: () => Promise<{ data?: Listing; error?: unknown }>) {
    setBusy(name);
    setError(null);
    const { data, error } = await call();
    setBusy(null);
    if (error || !data) return setError({ message: describe(error), code: (error as Problem | undefined)?.code });
    set(data);
  }

  async function addPhotos(files: FileList | null) {
    if (!files || !listing.data) return;
    setError(null);
    for (const file of [...files].slice(0, MAX_PHOTOS - listing.data.photos.length)) {
      const bad = checkPhoto(file);
      if (bad) return setError({ message: bad });
      setBusy("photo");
      try {
        const key = await uploadPhoto(file, async (contentType, size) => {
          const { data, error } = await api.POST("/api/v1/vendor/listings/{id}/photos/uploads", { params: { path: { id } }, body: { contentType, size } });
          if (error) throw new Error(describe(error));
          return data;
        });
        const { data, error } = await api.POST("/api/v1/vendor/listings/{id}/photos", { params: { path: { id } }, body: { key } });
        if (error || !data) throw new Error(describe(error));
        set(data);
      } catch (e) {
        setError({ message: (e as Error).message });
      } finally {
        setBusy(null);
      }
    }
  }

  if (listing.isLoading) return <PageLoading />;
  if (!listing.data) {
    return <Empty icon={ImagePlus} title="Listing not found">It may have been deleted.</Empty>;
  }
  const l = listing.data;
  const path = { params: { path: { id } } };
  const live = l.status === "ACTIVE" || l.status === "SOLD_OUT";

  return (
    <div className="grid animate-rise gap-6">
      <Link href="/seller/listings" className="flex w-fit items-center gap-1.5 text-sm font-semibold text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> Listings
      </Link>
      <PageTitle
        title={l.title}
        actions={
          <>
            {l.status === "DRAFT" || l.status === "PAUSED" ? (
              <Button onClick={() => act("publish", () => api.POST("/api/v1/vendor/listings/{id}/publish", path))} disabled={!!busy}>
                {busy === "publish" ? <Loader2 className="animate-spin" data-icon="inline-start" /> : <Rocket data-icon="inline-start" />}
                Publish
              </Button>
            ) : null}
            {live ? (
              <Button variant="outline" onClick={() => act("pause", () => api.POST("/api/v1/vendor/listings/{id}/pause", path))} disabled={!!busy}>
                <Pause data-icon="inline-start" /> Pause
              </Button>
            ) : null}
            {live ? (
              <Link href={`/listings/${l.id}`} className={buttonVariants({ variant: "ghost" })}>
                <ExternalLink data-icon="inline-start" /> View
              </Link>
            ) : null}
          </>
        }
      >
        <Pill tone={listingStatus[l.status].tone}>{listingStatus[l.status].label}</Pill>
      </PageTitle>

      {error ? (
        <div className="grid gap-2">
          <ErrorAlert message={error.message} />
          {error.code === "KYC_REQUIRED" || error.code === "PAYOUT_ACCOUNT_REQUIRED" ? (
            <Link href="/vendor/onboarding" className={buttonVariants({ variant: "outline", size: "sm", className: "justify-self-start" })}>
              Finish store setup
            </Link>
          ) : null}
        </div>
      ) : null}

      <Card className="grid gap-4">
        <div className="flex items-center justify-between gap-2">
          <h2 className="text-lg font-bold">Photos</h2>
          <span className="text-sm text-muted-foreground">
            {l.photos.length} of {MAX_PHOTOS} · the first is the cover
          </span>
        </div>
        <div className="grid grid-cols-3 gap-3 sm:grid-cols-6">
          {l.photos.map((p, i) => (
            <div key={p.id} className={cn("group relative aspect-square overflow-hidden rounded-2xl", i === 0 && "ring-3 ring-sun")}>
              <Photo src={p.thumbUrl} alt={`Photo ${i + 1}`} className="size-full" />
              <div className="absolute inset-x-1 bottom-1 flex justify-end gap-1">
                {i > 0 ? (
                  <Button size="icon-sm" variant="outline" aria-label="Make cover" onClick={() => act("cover", () => api.POST("/api/v1/vendor/listings/{id}/photos/{photoId}/cover", { params: { path: { id, photoId: p.id } } }))}>
                    <Star />
                  </Button>
                ) : null}
                <Button size="icon-sm" variant="outline" aria-label="Remove photo" onClick={() => act("remove", () => api.DELETE("/api/v1/vendor/listings/{id}/photos/{photoId}", { params: { path: { id, photoId: p.id } } }))}>
                  <Trash2 />
                </Button>
              </div>
            </div>
          ))}
          {l.photos.length < MAX_PHOTOS ? (
            <label className="grid aspect-square cursor-pointer place-items-center rounded-2xl border-2 border-dashed border-input text-center text-sm text-muted-foreground hover:border-primary hover:text-primary">
              <span className="grid justify-items-center gap-1">
                {busy === "photo" ? <Loader2 className="size-6 animate-spin" /> : <ImagePlus className="size-6" />}
                Add
              </span>
              <input type="file" accept="image/jpeg,image/png,image/webp" multiple className="sr-only" disabled={busy === "photo"} onChange={(e) => addPhotos(e.target.files)} />
            </label>
          ) : null}
        </div>
        <p className="text-xs text-muted-foreground">JPEG, PNG or WebP, up to 5 MB each. Clear, daylight photos sell faster.</p>
      </Card>

      <Card className="grid gap-4">
        <h2 className="text-lg font-bold">Details</h2>
        <ListingForm
          key={l.updatedAt}
          initial={l}
          submitLabel="Save changes"
          onSubmit={async (body) => {
            const { data, error } = await api.PUT("/api/v1/vendor/listings/{id}", { ...path, body });
            if (data) set(data);
            return { error };
          }}
        />
      </Card>

      <Card className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="font-sans text-base font-bold">Delete this listing</h2>
          <p className="text-sm text-muted-foreground">It disappears from Kova. Orders already placed aren&apos;t affected.</p>
        </div>
        <Button
          variant="destructive"
          disabled={!!busy}
          onClick={async () => {
            if (!window.confirm(`Delete “${l.title}”?`)) return;
            const { error } = await api.DELETE("/api/v1/vendor/listings/{id}", path);
            if (error) return setError({ message: describe(error) });
            void queryClient.invalidateQueries({ queryKey: sellerKeys.listings });
            router.push("/seller/listings");
          }}
        >
          <Trash2 data-icon="inline-start" /> Delete
        </Button>
      </Card>
    </div>
  );
}
