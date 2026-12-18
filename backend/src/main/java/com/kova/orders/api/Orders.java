package com.kova.orders.api;

import com.kova.shared.money.Money;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What other modules (disputes, notifications) need from orders. */
public interface Orders {

    record OrderSummary(UUID id, String ref, UUID buyerId, UUID vendorId, UUID listingId, String title, int quantity,
                        String status, Money price, Money serviceFee, Money total, @Nullable Instant paidAt,
                        @Nullable Instant shipBy, @Nullable Instant graceUntil, @Nullable Instant shippedAt,
                        @Nullable String trackingNote, @Nullable Instant autoReleaseAt,
                        @Nullable Long refundAmountKobo, @Nullable String closeReason, String deliveryName,
                        String deliveryCity, String deliveryState, Instant createdAt,
                        @Nullable Instant expectedBy, @Nullable Instant deliveredAt, @Nullable String shippedHow) {
    }

    Optional<OrderSummary> find(UUID orderId);

    /** Buyer opens a dispute: SHIPPED → DISPUTED, only before auto-release. Pauses auto-release. */
    /** Price of every order whose money is still held (paid, not yet released or refunded). */
    Money escrowTotal();

    void openDispute(UUID orderId, UUID buyerUserId, String reason);

    /** Admin decision: full release to the seller, or price refund to the buyer (SYSTEM.md §13). */
    void resolveDispute(UUID orderId, boolean releaseToSeller, UUID adminId, String reason);
}
