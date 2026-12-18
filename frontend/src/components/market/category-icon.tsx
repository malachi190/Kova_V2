import type { LucideProps } from "lucide-react";
import { createElement } from "react";
import { iconFor } from "@/lib/categories";

/** A category's icon by its key from the API (unknown keys draw a generic shape). */
export function CategoryIcon({ icon, ...props }: { icon: string | null | undefined } & LucideProps) {
  return createElement(iconFor(icon), { "aria-hidden": true, ...props });
}
