import type { MetadataRoute } from "next";

/** Lets phones install Kova to the home screen (SYSTEM.md §18). Icons: public/icons, made from app/icon.svg. */
export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/",
    name: "Kova: shop from verified sellers",
    short_name: "Kova",
    description: "A marketplace with escrow built in. Kova holds your payment until your order arrives.",
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: "#f6f8f4",
    theme_color: "#0b3b2c",
    lang: "en-NG",
    categories: ["shopping"],
    icons: [
      { src: "/icons/icon-192.png", sizes: "192x192", type: "image/png" },
      { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png" },
      { src: "/icons/maskable-512.png", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
    shortcuts: [
      { name: "Your orders", url: "/orders" },
      { name: "Your cart", url: "/cart" },
    ],
  };
}
