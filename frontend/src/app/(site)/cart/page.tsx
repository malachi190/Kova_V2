import type { Metadata } from "next";
import { RequireAuth } from "@/components/require-auth";
import { Cart } from "./cart";

export const metadata: Metadata = { title: "Your cart" };

export default function CartPage() {
  return (
    <RequireAuth>
      <Cart />
    </RequireAuth>
  );
}
