import type { Metadata, Viewport } from "next";
import { Figtree, Unbounded } from "next/font/google";
import { ServiceWorker } from "@/components/service-worker";
import "./globals.css";
import { Providers } from "./providers";

const figtree = Figtree({ variable: "--font-figtree", subsets: ["latin"], display: "swap" });
const unbounded = Unbounded({ variable: "--font-unbounded", subsets: ["latin"], weight: ["500", "700"], display: "swap" });

export const metadata: Metadata = {
  title: { default: "Kova: shop from verified sellers", template: "%s · Kova" },
  description: "A marketplace with escrow built in. Kova holds your payment until your order arrives.",
  applicationName: "Kova",
  appleWebApp: { capable: true, title: "Kova", statusBarStyle: "default" },
};

export const viewport: Viewport = { themeColor: "#0b3b2c" };

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en" className={`${figtree.variable} ${unbounded.variable} h-full`}>
      <body className="flex min-h-full flex-col">
        <Providers>{children}</Providers>
        <ServiceWorker />
      </body>
    </html>
  );
}
