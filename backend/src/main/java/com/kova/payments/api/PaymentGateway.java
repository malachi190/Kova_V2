package com.kova.payments.api;

import com.kova.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Taking money from buyers (SYSTEM.md §12). Paystack in real use, a simulator in tests.
 * Calls throw {@link PaymentProviderException} when the provider cannot be reached or fails (retry later).
 */
public interface PaymentGateway {

    /** Where to send the buyer to pay. The reference is ours (the order id), so retries are safe. */
    record Checkout(String reference, String authorizationUrl) {
    }

    enum ChargeStatus { SUCCESS, PENDING, FAILED, NOT_FOUND }

    /** What the provider says about a payment. Never trust a redirect or a webhook body; ask this. */
    record Charge(String reference, ChargeStatus status, Money amount, Money fees, @Nullable Instant paidAt,
                  @Nullable String channel, @Nullable String providerId) {

        public static Charge notFound(String reference) {
            return new Charge(reference, ChargeStatus.NOT_FOUND, Money.ZERO, Money.ZERO, null, null, null);
        }
    }

    enum RefundStatus { PENDING, PROCESSED, FAILED }

    record Refund(String id, RefundStatus status) {
    }

    Checkout initialize(String reference, Money amount, String email, String callbackUrl);

    Charge verify(String reference);

    /**
     * Refunds part or all of a payment. Safe to call again for the same payment: an existing refund is
     * returned instead of creating a second one.
     */
    Refund refund(String reference, Money amount, String note);

    Refund refundStatus(String refundId);

    /** Total of successful payments on a Lagos calendar day (reconciliation). */
    Money totalCollected(LocalDate day);

    String name();
}
