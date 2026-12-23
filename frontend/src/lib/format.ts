import type { components } from "@/lib/api/schema";

export type Schemas = components["schemas"];
export type OrderStatus = Schemas["OrderView"]["status"];

/** ₦12,500 (kobo → naira; shows kobo only when there are some). */
export function naira(kobo: number): string {
  const whole = kobo % 100 === 0;
  return "₦" + (kobo / 100).toLocaleString("en-NG", { minimumFractionDigits: whole ? 0 : 2, maximumFractionDigits: 2 });
}

const lagos = { timeZone: "Africa/Lagos" } as const;

/** Mon 21 Dec, 4:30 pm */
export function when(iso: string | null | undefined): string {
  if (!iso) return "";
  return new Date(iso).toLocaleString("en-GB", { ...lagos, weekday: "short", day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });
}

/** 21 Dec 2026 */
export function day(iso: string | null | undefined): string {
  if (!iso) return "";
  return new Date(iso).toLocaleDateString("en-GB", { ...lagos, day: "numeric", month: "short", year: "numeric" });
}

/** "in 3 hours", "2 days ago" */
export function relative(iso: string | null | undefined): string {
  if (!iso) return "";
  const diff = new Date(iso).getTime() - Date.now();
  const abs = Math.abs(diff);
  const rtf = new Intl.RelativeTimeFormat("en", { numeric: "auto" });
  if (abs < 3_600_000) return rtf.format(Math.round(diff / 60_000), "minute");
  if (abs < 86_400_000) return rtf.format(Math.round(diff / 3_600_000), "hour");
  return rtf.format(Math.round(diff / 86_400_000), "day");
}

export const conditionLabel: Record<Schemas["ListingCard"]["condition"], string> = {
  NEW: "New",
  LIKE_NEW: "Like new",
  USED: "Used",
};

/** What each order status means, from the buyer's and the seller's side. */
export const orderStatus: Record<OrderStatus, { label: string; tone: Tone; buyer: string; seller: string }> = {
  PENDING_PAYMENT: { label: "Awaiting payment", tone: "sun", buyer: "Finish paying to place this order.", seller: "The buyer hasn't paid yet. Don't ship." },
  PAID: { label: "Paid", tone: "mint", buyer: "Kova is holding your payment. The seller is getting your order ready.", seller: "Paid and held by Kova. Ship it and mark it shipped." },
  SHIP_OVERDUE: { label: "Late", tone: "danger", buyer: "The seller missed the ship-by date. If they don't ship soon, you're refunded automatically.", seller: "You missed the ship-by date. Ship now or the buyer is refunded." },
  SHIPPED: { label: "Shipped", tone: "mint", buyer: "On its way. When it arrives, give the rider your delivery code, or tap \"I've received it\".", seller: "On its way. On hand-over, the buyer's code marks it delivered; you're paid 24 hours later." },
  DELIVERED: { label: "Delivered", tone: "mint", buyer: "Delivered. Check it: accept to pay the seller, or report a problem within 24 hours.", seller: "Delivered. The buyer has 24 hours to check it, then the money is yours." },
  DISPUTED: { label: "In dispute", tone: "danger", buyer: "You reported a problem. The money stays held while Kova reviews it.", seller: "The buyer reported a problem. Respond from Disputes." },
  COMPLETED: { label: "Completed", tone: "forest", buyer: "Done. The seller has been paid.", seller: "Done. The money is in your wallet." },
  EXPIRED: { label: "Expired", tone: "muted", buyer: "Payment wasn't received in time.", seller: "The buyer didn't pay in time." },
  CANCELLED: { label: "Cancelled", tone: "muted", buyer: "This order was cancelled.", seller: "This order was cancelled." },
  REFUNDING: { label: "Refunding", tone: "sun", buyer: "Your refund is on its way.", seller: "Cancelled. The buyer is being refunded." },
  REFUNDED: { label: "Refunded", tone: "muted", buyer: "Your money has been sent back.", seller: "The buyer was refunded." },
};

export type Tone = "sun" | "mint" | "forest" | "danger" | "muted";

export const toneClass: Record<Tone, string> = {
  sun: "bg-sun/70 text-forest",
  mint: "bg-mint text-forest",
  forest: "bg-forest text-white",
  danger: "bg-destructive/10 text-destructive",
  muted: "bg-muted text-muted-foreground",
};

export const reportReason: Record<Schemas["ReportListingRequest"]["reason"], string> = {
  SCAM: "Looks like a scam",
  PROHIBITED: "Not allowed on Kova",
  FAKE: "Fake or copied brand",
  MISLEADING: "Wrong price, photos or description",
  OFFENSIVE: "Offensive",
  OTHER: "Something else",
};

export const personReportReason: Record<Schemas["ReportPersonRequest"]["reason"], string> = {
  SCAM: "Trying to scam people",
  OFF_KOVA_PAYMENT: "Asked for payment outside Kova",
  FAKE_ITEMS: "Sells fake items",
  ABUSE: "Rude or threatening",
  OTHER: "Something else",
  LOST_DISPUTES: "Lost several disputes",
};

export const disputeReason: Record<Schemas["DisputeView"]["reason"], string> = {
  NOT_RECEIVED: "I didn't receive it",
  NOT_AS_DESCRIBED: "Not as described",
  DAMAGED: "It arrived damaged",
  FAKE: "It's fake",
};

export const NIGERIAN_STATES = [
  "Abia", "Adamawa", "Akwa Ibom", "Anambra", "Bauchi", "Bayelsa", "Benue", "Borno", "Cross River", "Delta", "Ebonyi",
  "Edo", "Ekiti", "Enugu", "FCT Abuja", "Gombe", "Imo", "Jigawa", "Kaduna", "Kano", "Katsina", "Kebbi", "Kogi", "Kwara",
  "Lagos", "Nasarawa", "Niger", "Ogun", "Ondo", "Osun", "Oyo", "Plateau", "Rivers", "Sokoto", "Taraba", "Yobe", "Zamfara",
];

export const listingStatus: Record<Schemas["ListingDetail"]["status"], { label: string; tone: Tone }> = {
  ACTIVE: { label: "Live", tone: "mint" },
  DRAFT: { label: "Draft", tone: "muted" },
  PAUSED: { label: "Paused", tone: "sun" },
  SOLD_OUT: { label: "Sold out", tone: "forest" },
  REMOVED: { label: "Removed", tone: "muted" },
};
