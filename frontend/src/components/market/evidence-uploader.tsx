"use client";

import { Camera, Loader2 } from "lucide-react";
import { useState } from "react";
import { Photo } from "@/components/market/photo";
import { api, describe } from "@/lib/api/client";
import { checkPhoto, uploadPhoto } from "@/lib/upload";

/** Up to 5 dispute photos for one order, uploaded straight to storage. Calls onChange with the keys. */
export function EvidenceUploader({ orderId, onChange, onError }: { orderId: string; onChange: (keys: string[]) => void; onError: (m: string | null) => void }) {
  const [photos, setPhotos] = useState<{ key: string; url: string }[]>([]);
  const [busy, setBusy] = useState(false);

  async function add(files: FileList | null) {
    if (!files) return;
    onError(null);
    let next = photos;
    for (const file of [...files].slice(0, 5 - photos.length)) {
      const bad = checkPhoto(file);
      if (bad) return onError(bad);
      setBusy(true);
      try {
        const key = await uploadPhoto(file, async (contentType, size) => {
          const { data, error } = await api.POST("/api/v1/disputes/photos/uploads", { body: { orderId, contentType, size } });
          if (error) throw new Error(describe(error));
          return data;
        });
        next = [...next, { key, url: URL.createObjectURL(file) }];
        setPhotos(next);
        onChange(next.map((p) => p.key));
      } catch (e) {
        onError((e as Error).message);
      } finally {
        setBusy(false);
      }
    }
  }

  return (
    <div className="grid gap-2">
      <span className="text-sm font-semibold">Photos (up to 5)</span>
      <div className="flex flex-wrap gap-2">
        {photos.map((p) => (
          <Photo key={p.key} src={p.url} alt="Your photo" className="size-20 rounded-xl" />
        ))}
        {photos.length < 5 ? (
          <label className="grid size-20 cursor-pointer place-items-center rounded-xl border-2 border-dashed border-input text-muted-foreground hover:border-primary hover:text-primary">
            {busy ? <Loader2 className="size-5 animate-spin" /> : <Camera className="size-5" />}
            <span className="sr-only">Add photos</span>
            <input type="file" accept="image/jpeg,image/png,image/webp" multiple className="sr-only" onChange={(e) => add(e.target.files)} disabled={busy} />
          </label>
        ) : null}
      </div>
    </div>
  );
}
