package com.kova.orders.api;

import java.time.Instant;
import java.util.UUID;

/** How a seller has handled their paid orders, for the trust score. */
public interface SellerRecords {

    /**
     * @param shipped       orders that were shipped
     * @param shippedOnTime of those, shipped by the ship-by date
     * @param notShipped    paid orders the seller cancelled or never shipped
     */
    record SellerRecord(int completed, int shipped, int shippedOnTime, int notShipped) {
    }

    /** Orders paid since {@code since}. */
    SellerRecord of(UUID vendorId, Instant since);
}
