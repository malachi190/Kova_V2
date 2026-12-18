package com.kova.orders.api;

/**
 * Events the orders module publishes (outbox → RabbitMQ). Payload: {@code orderId}, {@code vendorId},
 * {@code buyerId} and, where useful, a {@code reason}. Consumers load details with {@link Orders#find}.
 */
public final class OrderEvents {

    public static final String PAID = "order.paid";
    public static final String PAYMENT_FLAGGED = "order.payment-flagged";
    public static final String SHIPPED = "order.shipped";
    public static final String SHIP_OVERDUE = "order.ship-overdue";
    public static final String COMPLETED = "order.completed";
    public static final String CANCELLED = "order.cancelled";
    public static final String EXPIRED = "order.expired";
    public static final String DISPUTED = "order.disputed";
    /** Worker asks Paystack for the refund. */
    public static final String REFUND_REQUESTED = "order.refund-requested";
    public static final String REFUNDED = "order.refunded";
    public static final String REFUND_FAILED = "order.refund-failed";
    public static final String SHIP_REMINDER = "order.ship-reminder";
    public static final String CONFIRM_REMINDER = "order.confirm-reminder";
    /** Proof of delivery (code or the buyer's tap): the 24h check window starts. */
    public static final String DELIVERED = "order.delivered";
    /** A few hours left in the check window: accept or report a problem. */
    public static final String CHECK_REMINDER = "order.check-reminder";
    /** Five wrong delivery codes: code entry locked until an admin unlocks it. */
    public static final String DELIVERY_CODE_LOCKED = "order.delivery-code-locked";

    private OrderEvents() {
    }
}
