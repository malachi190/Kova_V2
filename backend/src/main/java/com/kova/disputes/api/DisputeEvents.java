package com.kova.disputes.api;

/** Payload: {@code disputeId}, {@code orderId}, {@code buyerId}, {@code vendorId}, maybe {@code resolution}. */
public final class DisputeEvents {

    public static final String OPENED = "dispute.opened";
    public static final String RESPONDED = "dispute.responded";
    public static final String ESCALATED = "dispute.escalated";
    public static final String RESOLVED = "dispute.resolved";

    private DisputeEvents() {
    }
}
