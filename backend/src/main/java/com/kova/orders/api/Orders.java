package com.kova.orders.api;

import com.kova.shared.money.Money;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What other modules (disputes, notifications) need from orders. */
public interface Orders {

    record OrderLine(String title, int quantity, Money unitPrice, Money price) {
    }

    /** {@code title} and {@code quantity} sum up an order with several {@code items} ("Jacket + 2 more", 1). */
    record OrderSummary(UUID id, String ref, UUID buyerId, UUID vendorId, UUID listingId, String title, int quantity,
                        String status, Money price, Money serviceFee, Money total, @Nullable Instant paidAt,
                        @Nullable Instant shipBy, @Nullable Instant graceUntil, @Nullable Instant shippedAt,
                        @Nullable String trackingNote, @Nullable Instant autoReleaseAt,
                        @Nullable Long refundAmountKobo, @Nullable String closeReason, String deliveryName,
                        String deliveryCity, String deliveryState, Instant createdAt,
                        @Nullable Instant expectedBy, @Nullable Instant deliveredAt, @Nullable String shippedHow,
                        List<OrderLine> items) {
    }

    Optional<OrderSummary> find(UUID orderId);

    /** Price of every order whose money is still held (paid, not yet released or refunded). */
    Money escrowTotal();

    /** Buyer opens a dispute: SHIPPED or DELIVERED → DISPUTED, only before auto-release. Pauses auto-release. */
    void openDispute(UUID orderId, UUID buyerUserId, String reason);

    /** Admin decision: full release to the seller, or price refund to the buyer (SYSTEM.md §13). */
    void resolveDispute(UUID orderId, boolean releaseToSeller, UUID adminId, String reason);
}
