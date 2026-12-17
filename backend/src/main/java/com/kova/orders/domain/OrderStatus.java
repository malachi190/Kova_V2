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
    DISPUTED,
    COMPLETED,
    REFUNDING,
    REFUNDED;

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            PENDING_PAYMENT, EnumSet.of(PAID, EXPIRED, CANCELLED),
            // A payment that lands after expiry or after the buyer cancelled is still the buyer's money:
            // revive the order if stock allows, otherwise refund it.
            EXPIRED, EnumSet.of(PAID, REFUNDING),
            CANCELLED, EnumSet.of(PAID, REFUNDING),
            PAID, EnumSet.of(SHIPPED, SHIP_OVERDUE, REFUNDING),
            SHIP_OVERDUE, EnumSet.of(SHIPPED, REFUNDING),
            SHIPPED, EnumSet.of(COMPLETED, DISPUTED),
            DISPUTED, EnumSet.of(COMPLETED, REFUNDING),
            REFUNDING, EnumSet.of(REFUNDED),
            COMPLETED, EnumSet.noneOf(OrderStatus.class),
            REFUNDED, EnumSet.noneOf(OrderStatus.class));

    /** Statuses whose price sits in the vendor's Pending balance (ledger invariant, SYSTEM.md §10.3). */
    public static final Set<OrderStatus> IN_ESCROW = EnumSet.of(PAID, SHIP_OVERDUE, SHIPPED, DISPUTED, REFUNDING);

    public boolean canMoveTo(OrderStatus target) {
        return ALLOWED.get(this).contains(target);
    }
}
