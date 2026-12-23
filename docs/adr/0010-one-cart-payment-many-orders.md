# 0010. One cart payment, one order per seller

- Status: accepted
- Date: 2026-12-23

## Context
A buyer can fill a cart from several sellers and should pay once. But shipping, delivery, disputes,
refunds and payouts all happen per seller, and Phase 2 built them around one order with one payment.

## Decision
- **An order still belongs to one seller.** A cart payment creates one order per seller, all in one
  transaction, each with its own service fee (owner decision 2026-12-18) and its own escrow.
- **No `checkouts` table.** `orders.checkout_id` groups the orders and is the Paystack reference. It
  equals the order's own id when there is only one order, so *Buy now* and old orders work the same way.
- **Lines live in `order_items`.** The order keeps a summary title and its total, so lists, emails and
  the ledger didn't have to change.
- Paystack's single fee is split by order total with largest remainders, so the parts add up exactly.
- Before payment the checkout acts as one (pay, expire, cancel). After payment every order acts alone;
  a refund is a partial refund whose note starts with the order number, which is how a retry finds it.
- The cart is stored on the server as ids and quantities only. The buyer sends back the total they saw;
  if it no longer matches, nothing is placed.
- Locks are always taken in the same order (sellers, listings, orders, each by id) to avoid deadlocks.

## Consequences
- Everything after payment works for cart orders without new code.
- One late or failed seller never holds up the others.
- Refunds depend on Paystack accepting several partial refunds per payment: checked in test mode, still
  to be confirmed for live (SYSTEM.md §24).
- Paystack shows one payment where Kova shows several orders; the admin order page links them by reference.
