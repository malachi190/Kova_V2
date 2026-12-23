"use client";

import { useEffect } from "react";

/** Registers the offline page (public/sw.js). Production only: in development it would get in the way. */
export function ServiceWorker() {
  useEffect(() => {
    if (process.env.NODE_ENV !== "production" || !("serviceWorker" in navigator)) return;
    navigator.serviceWorker.register("/sw.js", { updateViaCache: "none" }).catch(() => {
      // Not essential: the site works the same without it.
    });
  }, []);
  return null;
}
