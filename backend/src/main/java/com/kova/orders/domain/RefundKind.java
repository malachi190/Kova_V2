package com.kova.orders.domain;

/** Who was at fault decides what the buyer gets back (SYSTEM.md §11.3). */
public enum RefundKind {
    /** Buyer or vendor cancelled, or a dispute was refunded: the price. Kova keeps the service fee. */
    PRICE_ONLY,
    /** Kova's side at fault (late payment with no stock, missed ship deadline): all but Paystack's fee. */
    FULL_MINUS_PROVIDER_FEE
}
