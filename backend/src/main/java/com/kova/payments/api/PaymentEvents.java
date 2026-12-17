package com.kova.payments.api;

/**
 * Events the payments module publishes (outbox → RabbitMQ) when Paystack tells us something happened.
 * Payloads carry only the reference: consumers ask the provider for the truth before acting.
 */
public final class PaymentEvents {

    /** {@code {"reference": orderId}} after a {@code charge.success} webhook. */
    public static final String CHARGE_SUCCEEDED = "payment.charge-succeeded";
    /** {@code {"reference": withdrawalId}} after {@code transfer.success|failed|reversed}. */
    public static final String TRANSFER_UPDATED = "payment.transfer-updated";
    /** {@code {"reference": orderId}} after {@code refund.processed|failed}. */
    public static final String REFUND_UPDATED = "payment.refund-updated";

    private PaymentEvents() {
    }
}
