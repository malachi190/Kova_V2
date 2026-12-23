import { ImageOff } from "lucide-react";
import { cn } from "cn";

/**
 * A listing or evidence photo from object storage. Plain <img>: the worker already makes a small
 * version for cards and lists (thumbUrl), and both are served from the bucket's CDN, so Next's optimizer would only add a hop.
 */
export function Photo({ src, alt, className }: { src?: string | null; alt: string; className?: string }) {
  if (!src) {
    return (
      <div className={cn("grid place-items-center bg-muted text-muted-foreground", className)}>
        <ImageOff className="size-8" aria-hidden />
        <span className="sr-only">{alt}</span>
      </div>
    );
  }
  // eslint-disable-next-line @next/next/no-img-element
  return <img src={src} alt={alt} loading="lazy" className={cn("bg-muted object-cover", className)} />;
}
