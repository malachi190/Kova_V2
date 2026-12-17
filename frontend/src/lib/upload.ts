/**
 * Uploads a photo straight to storage with a presigned URL from the API (the file never passes
 * through Kova's servers). `presign` asks the API for the URL; returns the object key to attach.
 */
export const PHOTO_TYPES = ["image/jpeg", "image/png", "image/webp"];
export const MAX_PHOTO_BYTES = 5 * 1024 * 1024;

export function checkPhoto(file: File): string | null {
  if (!PHOTO_TYPES.includes(file.type)) return "Use a JPEG, PNG or WebP photo.";
  if (file.size > MAX_PHOTO_BYTES) return "That photo is over 5 MB.";
  return null;
}

export async function uploadPhoto(
  file: File,
  presign: (contentType: string, size: number) => Promise<{ key: string; uploadUrl: string; contentType: string }>,
): Promise<string> {
  const target = await presign(file.type, file.size);
  let res: Response;
  try {
    res = await fetch(target.uploadUrl, { method: "PUT", body: file, headers: { "Content-Type": target.contentType } });
  } catch {
    // Network down, or storage refused the browser (CORS): the request never completed.
    throw new Error("The photo couldn't be uploaded. Check your connection and try again.");
  }
  if (!res.ok) throw new Error("The upload didn't go through. Try again.");
  return target.key;
}
