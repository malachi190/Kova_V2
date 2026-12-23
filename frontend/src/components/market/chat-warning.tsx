import { ShieldAlert } from "lucide-react";
import type { Schemas } from "@/lib/format";

type Kind = Schemas["ChatMessageView"]["flags"][number];

export const contactKind: Record<Kind, string> = {
  PHONE: "phone number",
  ACCOUNT_NUMBER: "account number",
  EMAIL: "email address",
  LINK: "link",
  OTHER_APP: "another app",
  OUTSIDE_PAYMENT: "payment outside Kova",
};

/** Under a message with contact details: what it means for whoever is reading. */
export function ChatWarning({ mine }: { mine: boolean }) {
  return (
    <p className="flex max-w-[85%] gap-2 rounded-2xl bg-sun/50 px-3 py-2 text-[13px] text-forest sm:max-w-[70%]">
      <ShieldAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
      <span>
        {mine
          ? "This looks like contact details or a payment outside Kova. Our team reviews messages like this. Keep the deal here: Kova only protects what's paid and agreed on Kova."
          : "Careful: Kova can't protect you if you pay or chat elsewhere. Never pay or get paid directly, and never share a delivery code here."}
      </span>
    </p>
  );
}
