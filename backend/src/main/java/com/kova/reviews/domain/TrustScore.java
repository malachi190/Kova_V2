package com.kova.reviews.domain;

import org.jspecify.annotations.Nullable;

/**
 * A seller's trust score, 0 to 100, from the last 12 months (SYSTEM.md §16): reviews 40, disputes 30,
 * shipping on time 20, number of completed orders 10.
 * <p>
 * With few orders one bad day would swing everything, so the review average starts from {@link #PRIOR}
 * neutral reviews, and there is no score at all before {@link #MIN_COMPLETED} completed orders.
 */
public record TrustScore(int completed, int shipped, int shippedOnTime, int notShipped, int disputesLost, int reviews,
                         int ratingSum) {

    static final int MIN_COMPLETED = 5;
    static final int BADGE_COMPLETED = 10;
    static final int BADGE_REVIEWS = 3;
    static final int BADGE_SCORE = 80;
    private static final int PRIOR = 5;
    private static final double PRIOR_RATING = 4.0;
    /** Losing one order in ten to disputes takes all the dispute points. */
    private static final double WORST_DISPUTE_RATE = 0.10;

    public @Nullable Integer score() {
        if (completed < MIN_COMPLETED) {
            return null;
        }
        double rating = (ratingSum + PRIOR * PRIOR_RATING) / (reviews + PRIOR);
        double points = 40 * (rating - 1) / 4
                + 30 * Math.max(0, 1 - disputeRate() / WORST_DISPUTE_RATE)
                + 20 * onTimeRate()
                + 10 * Math.min(1, completed / 20.0);
        return (int) Math.round(points);
    }

    /** The public badge: enough history, a high score, and no weak spot hidden by the average. */
    public boolean trusted() {
        Integer score = score();
        return score != null && score >= BADGE_SCORE && completed >= BADGE_COMPLETED && reviews >= BADGE_REVIEWS
                && averageRating() >= 4.0 && onTimeRate() >= 0.9 && disputeRate() <= 0.05;
    }

    public double averageRating() {
        return reviews == 0 ? 0 : (double) ratingSum / reviews;
    }

    /** Of the paid orders the seller had to ship. 1 when there were none. */
    public double onTimeRate() {
        int due = shipped + notShipped;
        return due == 0 ? 1 : (double) shippedOnTime / due;
    }

    private double disputeRate() {
        int finished = completed + disputesLost;
        return finished == 0 ? 0 : (double) disputesLost / finished;
    }
}
