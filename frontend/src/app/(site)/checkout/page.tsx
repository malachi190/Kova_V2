import type { Metadata } from "next";
import { RequireAuth } from "@/components/require-auth";
import { CartCheckout } from "./cart-checkout";

export const metadata: Metadata = { title: "Checkout" };

export default function CartCheckoutPage() {
  return (
    <RequireAuth>
      <CartCheckout />
    </RequireAuth>
  );
}
