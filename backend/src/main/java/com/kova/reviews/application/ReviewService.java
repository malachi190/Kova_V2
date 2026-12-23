package com.kova.reviews.application;

import com.kova.identity.api.UserDirectory;
import com.kova.orders.api.Orders;
import com.kova.orders.api.Orders.OrderSummary;
import com.kova.reviews.api.ReviewEvents;
import com.kova.reviews.infrastructure.ReviewStore;
import com.kova.reviews.infrastructure.ReviewStore.Review;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.vendor.api.VendorDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One review per completed order, by its buyer; one reply, by its seller (SYSTEM.md §16). */
@Service
public class ReviewService {

    public static final Duration EDIT_WINDOW = Duration.ofDays(14);

    private final ReviewStore reviews;
    private final Orders orders;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final RateLimiter limiter;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final Clock clock;

    ReviewService(ReviewStore reviews, Orders orders, VendorDirectory vendors, UserDirectory users, RateLimiter limiter,
                  Outbox outbox, AuditTrail audit, Clock clock) {
        this.reviews = reviews;
        this.orders = orders;
        this.vendors = vendors;
        this.users = users;
        this.limiter = limiter;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the buyer or the seller of this order sees. */
    public record OrderReview(@Nullable Review review, boolean canWrite) {
    }

    @Transactional(readOnly = true)
    public OrderReview ofOrder(UUID orderId, UUID userId) {
        OrderSummary o = orders.find(orderId).filter(x -> x.buyerId().equals(userId) || sells(userId, x.vendorId()))
                .orElseThrow(ReviewService::orderNotFound);
        Optional<Review> r = reviews.byOrder(orderId);
        boolean buyer = o.buyerId().equals(userId);
        return new OrderReview(r.orElse(null), buyer && completed(o) && r.map(this::editable).orElse(true));
    }

    /** Writes the review, or changes it within 14 days. */
    @Transactional
    public Review write(UUID orderId, UUID buyerId, int rating, @Nullable String comment) {
        limiter.check("review", buyerId.toString());
        OrderSummary o = orders.find(orderId).filter(x -> x.buyerId().equals(buyerId)).orElseThrow(ReviewService::orderNotFound);
        if (!completed(o)) {
            throw KovaException.unprocessable("ORDER_NOT_COMPLETE", "You can review an order once it's complete.");
        }
        String text = comment == null || comment.isBlank() ? null : comment.strip();
        Instant now = clock.instant();
        Review fresh = new Review(ReviewStore.newId(), orderId, buyerId, o.vendorId(), o.title(), users.publicName(buyerId), rating,
                text, now, null, null, null, null);
        if (reviews.add(fresh)) {
            publish(ReviewEvents.POSTED, fresh);
            return fresh;
        }
        Review existing = reviews.byOrder(orderId).orElseThrow();
        if (!editable(existing)) {
            throw KovaException.conflict("REVIEW_LOCKED", "Reviews can be changed for 14 days, and this one is older or was removed.");
        }
        reviews.edit(existing.id(), rating, text, now);
        publish(ReviewEvents.CHANGED, existing);
        return reviews.byOrder(orderId).orElseThrow();
    }

    @Transactional
    public Review reply(UUID reviewId, UUID sellerUserId, String text) {
        limiter.check("review", sellerUserId.toString());
        Review r = reviews.byId(reviewId).filter(x -> x.hiddenAt() == null && sells(sellerUserId, x.vendorId()))
                .orElseThrow(ReviewService::notFound);
        if (!reviews.reply(reviewId, text.strip(), clock.instant())) {
            throw KovaException.conflict("ALREADY_REPLIED", "You've already replied to this review.");
        }
        publish(ReviewEvents.REPLIED, r);
        return reviews.byId(reviewId).orElseThrow();
    }

    /** Admin: takes a review out of sight and out of the score; {@code reason} null puts it back. */
    @Transactional
    public Review setHidden(UUID reviewId, @Nullable String reason) {
        Review r = reviews.byId(reviewId).orElseThrow(ReviewService::notFound);
        if ((r.hiddenAt() != null) == (reason != null)) {
            throw KovaException.conflict("REVIEW_STATE", reason != null ? "That review is already hidden." : "That review isn't hidden.");
        }
        reviews.hide(reviewId, reason, clock.instant());
        audit.record(reason != null ? "reviews.hidden" : "reviews.shown", "review", reviewId, null,
                reason != null ? Map.of("reason", reason) : null);
        publish(ReviewEvents.CHANGED, r);
        return reviews.byId(reviewId).orElseThrow();
    }

    private boolean editable(Review r) {
        return r.hiddenAt() == null && clock.instant().isBefore(r.createdAt().plus(EDIT_WINDOW));
    }

    private boolean sells(UUID userId, UUID vendorId) {
        return vendors.findByUserId(userId).filter(v -> v.id().equals(vendorId)).isPresent();
    }

    private static boolean completed(OrderSummary o) {
        return "COMPLETED".equals(o.status());
    }

    private void publish(String type, Review r) {
        outbox.publish(type, Map.of("reviewId", r.id(), "orderId", r.orderId(), "vendorId", r.vendorId(), "buyerId", r.buyerId(),
                "rating", r.rating()));
    }

    static KovaException notFound() {
        return KovaException.notFound("REVIEW_NOT_FOUND", "That review does not exist.");
    }

    static KovaException orderNotFound() {
        return KovaException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
    }
}
