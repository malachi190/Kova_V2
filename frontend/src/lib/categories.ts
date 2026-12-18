import {
  Baby, Bike, BookOpen, Briefcase, Camera, CarFront, Dumbbell, Gamepad2, Gem, Gift, Headphones, House, Laptop, Leaf, Music,
  PawPrint, Refrigerator, Shapes, Shirt, Smartphone, Sofa, Sparkles, Tv, Utensils, Watch, Wrench, type LucideIcon,
} from "lucide-react";
import type { Schemas } from "@/lib/format";

/** The category tree comes from the API (admins manage it); icons and tile colours are the web app's. */
export type Category = Schemas["CategoryView"];
export type Subcategory = Schemas["SubcategoryView"];

/** Icon keys the API allows (CategoryService.ICONS) → the icon drawn. */
export const CATEGORY_ICONS: Record<string, LucideIcon> = {
  smartphone: Smartphone, tv: Tv, laptop: Laptop, shirt: Shirt, sparkles: Sparkles, sofa: Sofa, refrigerator: Refrigerator,
  baby: Baby, dumbbell: Dumbbell, car: CarFront, gamepad: Gamepad2, shapes: Shapes, home: House, gem: Gem, book: BookOpen,
  music: Music, camera: Camera, watch: Watch, bike: Bike, wrench: Wrench, paw: PawPrint, leaf: Leaf, utensils: Utensils,
  briefcase: Briefcase, gift: Gift, headphones: Headphones,
};

export const iconFor = (key: string | null | undefined): LucideIcon => CATEGORY_ICONS[key ?? ""] ?? Shapes;

const TINTS = [
  "bg-mint text-forest",
  "bg-sun/60 text-forest",
  "bg-[#e3eefc] text-[#1d4f91]",
  "bg-[#fde8ef] text-[#9c2457]",
  "bg-[#f1e9fd] text-[#5b2a9c]",
  "bg-[#fdeedd] text-[#8a4a10]",
];

/** Tile colour by place in the list, so neighbours differ. */
export const tintAt = (index: number) => TINTS[index % TINTS.length];

/** Where a slug sits: its top-level category (and place), and the subcategory if it is one. */
export function locate(tree: Category[] | null | undefined, slug: string | null | undefined) {
  if (!tree || !slug) return null;
  for (const [index, top] of tree.entries()) {
    if (top.slug === slug) return { top, index, sub: undefined as Subcategory | undefined };
    const sub = top.subcategories.find((s) => s.slug === slug);
    if (sub) return { top, index, sub };
  }
  return null;
}
