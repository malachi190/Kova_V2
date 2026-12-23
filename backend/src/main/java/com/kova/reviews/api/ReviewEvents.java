package com.kova.reviews.api;

/** Payload: {@code reviewId}, {@code orderId}, {@code vendorId}, {@code buyerId}, {@code rating}; the badge: {@code vendorId}. */
public final class ReviewEvents {

    public static final String POSTED = "review.posted";
    /** Edited, hidden or shown again: the seller's trust record changes. */
    public static final String CHANGED = "review.changed";
    public static final String REPLIED = "review.replied";
    public static final String BADGE_EARNED = "trust.badge-earned";

    private ReviewEvents() {
    }
}
