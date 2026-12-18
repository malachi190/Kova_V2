package com.kova.orders.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** The order state machine (SYSTEM.md §9.2). Allowed moves are listed here and nowhere else. */
public enum OrderStatus {
    PENDING_PAYMENT,
    PAID,
    EXPIRED,
    CANCELLED,
    SHIP_OVERDUE,
    SHIPPED,
    DELIVERED,
    DISPUTED,
    COMPLETED,
    REFUNDING,
    REFUNDED;

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.ofEntries(
            Map.entry(PENDING_PAYMENT, EnumSet.of(PAID, EXPIRED, CANCELLED)),
            // A payment that lands after expiry or after the buyer cancelled is still the buyer's money:
            // revive the order if stock allows, otherwise refund it.
            Map.entry(EXPIRED, EnumSet.of(PAID, REFUNDING)),
            Map.entry(CANCELLED, EnumSet.of(PAID, REFUNDING)),
            Map.entry(PAID, EnumSet.of(SHIPPED, SHIP_OVERDUE, REFUNDING)),
            Map.entry(SHIP_OVERDUE, EnumSet.of(SHIPPED, REFUNDING)),
            // Delivered = proof of delivery (code or the buyer's tap); then a 24h check window (SYSTEM.md §9.4).
            Map.entry(SHIPPED, EnumSet.of(DELIVERED, COMPLETED, DISPUTED)),
            Map.entry(DELIVERED, EnumSet.of(COMPLETED, DISPUTED)),
            Map.entry(DISPUTED, EnumSet.of(COMPLETED, REFUNDING)),
            Map.entry(REFUNDING, EnumSet.of(REFUNDED)),
            Map.entry(COMPLETED, EnumSet.noneOf(OrderStatus.class)),
            Map.entry(REFUNDED, EnumSet.noneOf(OrderStatus.class)));

    /** Statuses whose price sits in the vendor's Pending balance (ledger invariant, SYSTEM.md §10.3). */
    public static final Set<OrderStatus> IN_ESCROW = EnumSet.of(PAID, SHIP_OVERDUE, SHIPPED, DELIVERED, DISPUTED, REFUNDING);

    public boolean canMoveTo(OrderStatus target) {
        return ALLOWED.get(this).contains(target);
    }
}
