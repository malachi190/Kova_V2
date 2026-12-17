import {
  Baby, CarFront, Dumbbell, Gamepad2, Laptop, Refrigerator, Shapes, Shirt, Smartphone, Sofa, Sparkles, Tv, type LucideIcon,
} from "lucide-react";
import type { Schemas } from "@/lib/format";

export type CategoryCode = Schemas["CategoryView"]["code"];

/** Same order and labels as the backend's Category enum; icons and tile colours are the web app's. */
export const CATEGORIES: { code: CategoryCode; label: string; icon: LucideIcon; tint: string }[] = [
  { code: "PHONES_TABLETS", label: "Phones & tablets", icon: Smartphone, tint: "bg-mint text-forest" },
  { code: "ELECTRONICS", label: "Electronics", icon: Tv, tint: "bg-sun/60 text-forest" },
  { code: "COMPUTERS", label: "Computers", icon: Laptop, tint: "bg-[#e3eefc] text-[#1d4f91]" },
  { code: "FASHION", label: "Fashion", icon: Shirt, tint: "bg-[#fde8ef] text-[#9c2457]" },
  { code: "BEAUTY", label: "Health & beauty", icon: Sparkles, tint: "bg-[#f1e9fd] text-[#5b2a9c]" },
  { code: "HOME", label: "Home & furniture", icon: Sofa, tint: "bg-[#fdeedd] text-[#8a4a10]" },
  { code: "APPLIANCES", label: "Appliances", icon: Refrigerator, tint: "bg-mint text-forest" },
  { code: "BABY_KIDS", label: "Babies & kids", icon: Baby, tint: "bg-sun/60 text-forest" },
  { code: "SPORTS", label: "Sports & fitness", icon: Dumbbell, tint: "bg-[#e3eefc] text-[#1d4f91]" },
  { code: "VEHICLE_PARTS", label: "Vehicle parts", icon: CarFront, tint: "bg-[#fde8ef] text-[#9c2457]" },
  { code: "HOBBIES", label: "Books, music & games", icon: Gamepad2, tint: "bg-[#f1e9fd] text-[#5b2a9c]" },
  { code: "OTHER", label: "Other", icon: Shapes, tint: "bg-muted text-forest" },
];

export const categoryOf = (code: string | null | undefined) => CATEGORIES.find((c) => c.code === code);
