package com.kova.reviews.api;

import com.kova.reviews.application.ReviewService;
import com.kova.reviews.application.TrustService;
import com.kova.reviews.domain.TrustScore;
import com.kova.reviews.infrastructure.ReviewStore;
import com.kova.reviews.infrastructure.ReviewStore.Ratings;
import com.kova.reviews.infrastructure.ReviewStore.Review;
import com.kova.reviews.infrastructure.TrustRecords.Stored;
import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.web.Cursor;
import com.kova.vendor.api.VendorDirectory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Reviews and trust", description = "Reviews of completed orders, and how far a seller can be trusted.")
class ReviewController {

    record WriteReviewRequest(@NotNull @Min(1) @Max(5) Integer rating, @Nullable @Size(max = 1000) String comment) {
    }

    record ReplyRequest(@NotBlank @Size(max = 1000) String text) {
    }

    record HideReviewRequest(@NotBlank @Size(min = 5, max = 300) String reason) {
    }

    record ReviewView(UUID id, String reviewerName, int rating, @Nullable String comment, String itemTitle, Instant createdAt,
                      @Nullable String reply, @Nullable Instant repliedAt, @Schema(description = "An admin took it down") boolean hidden) {

        static ReviewView of(Review r) {
            return new ReviewView(r.id(), r.reviewerName(), r.rating(), r.comment(), r.itemTitle(), r.createdAt(), r.reply(),
                    r.repliedAt(), r.hiddenAt() != null);
        }
    }

    record OrderReviewView(@Nullable ReviewView review, @Schema(description = "You may write or change it now") boolean canWrite) {
    }

    record ReviewPage(List<ReviewView> items, @Nullable String nextCursor) {
    }

    record StoreTrust(@Schema(description = "Kova's badge for a strong track record") boolean trusted,
                      @Nullable @Schema(description = "Average of all reviews, one decimal; null before the first") Double rating,
                      int reviews, @Schema(description = "How many 1-, 2-, 3-, 4- and 5-star reviews") List<Integer> stars,
                      @Nullable @Schema(description = "Percent of the last 12 months' orders shipped by their date; null under 5 orders") Integer onTimePercent) {
    }

    record SellerTrust(boolean trusted, @Nullable @Schema(description = "0 to 100; null until 5 completed orders") Integer score,
                       int completed, int disputesLost, int onTimePercent, @Nullable Double rating, int reviews) {
    }

    private final ReviewService reviews;
    private final ReviewStore store;
    private final TrustService trust;
    private final VendorDirectory vendors;

    ReviewController(ReviewService reviews, ReviewStore store, TrustService trust, VendorDirectory vendors) {
        this.reviews = reviews;
        this.store = store;
        this.trust = trust;
        this.vendors = vendors;
    }

    @GetMapping("/api/v1/orders/{id}/review")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "The review of this order, for its buyer and seller.")
    OrderReviewView ofOrder(@PathVariable UUID id) {
        ReviewService.OrderReview r = reviews.ofOrder(id, CurrentUser.id());
        return new OrderReviewView(r.review() == null ? null : ReviewView.of(r.review()), r.canWrite());
    }

    @PutMapping("/api/v1/orders/{id}/review")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Buyer: review a completed order, or change the review within 14 days.")
    ReviewView write(@PathVariable UUID id, @Valid @RequestBody WriteReviewRequest r) {
        return ReviewView.of(reviews.write(id, CurrentUser.id(), r.rating(), r.comment()));
    }

    @GetMapping("/api/v1/stores/{id}/reviews")
    @Operation(summary = "A store's reviews, newest first.")
    ReviewPage ofStore(@PathVariable UUID id, @RequestParam(required = false) String cursor,
                       @RequestParam(defaultValue = "10") int limit) {
        int size = Math.clamp(limit, 1, 50);
        String[] after = Cursor.decode(cursor, 2);
        List<Review> found;
        try {
            found = store.page(id, after == null ? null : Instant.parse(after[0]), after == null ? null : UUID.fromString(after[1]), size + 1);
        } catch (java.time.DateTimeException | IllegalArgumentException e) {
            throw Cursor.badCursor();
        }
        boolean more = found.size() > size;
        List<Review> page = more ? found.subList(0, size) : found;
        return new ReviewPage(page.stream().map(ReviewView::of).toList(),
                more ? Cursor.encode(page.getLast().createdAt(), page.getLast().id()) : null);
    }

    @GetMapping("/api/v1/stores/{id}/trust")
    @Operation(summary = "A store's rating, badge and shipping record.")
    StoreTrust trust(@PathVariable UUID id) {
        if (vendors.find(id).filter(VendorDirectory.VendorSummary::canSell).isEmpty()) {
            throw KovaException.notFound("STORE_NOT_FOUND", "That store does not exist.");
        }
        Stored t = trust.of(id);
        Ratings all = store.ratings(id, null);
        TrustScore s = t.score();
        return new StoreTrust(t.trusted(), average(all.count(), all.sum()), all.count(), all.stars(),
                s.shipped() + s.notShipped() < 5 ? null : percent(s.onTimeRate()));
    }

    @GetMapping("/api/v1/vendor/trust")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Seller: your own score and what it is made of (last 12 months).")
    SellerTrust mine() {
        UUID vendor = vendors.findByUserId(CurrentUser.id()).map(VendorDirectory.VendorSummary::id)
                .orElseThrow(() -> KovaException.notFound("STORE_NOT_FOUND", "Set up your store first."));
        Stored t = trust.of(vendor);
        TrustScore s = t.score();
        return new SellerTrust(t.trusted(), s.score(), s.completed(), s.disputesLost(), percent(s.onTimeRate()),
                average(s.reviews(), s.ratingSum()), s.reviews());
    }

    @PostMapping("/api/v1/vendor/reviews/{id}/reply")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Seller: reply once to a review. Everyone sees it.")
    ReviewView reply(@PathVariable UUID id, @Valid @RequestBody ReplyRequest r) {
        return ReviewView.of(reviews.reply(id, CurrentUser.id(), r.text()));
    }

    @PostMapping("/api/v1/admin/reviews/{id}/hide")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Admin: take a review down. It stops counting.")
    ReviewView hide(@PathVariable UUID id, @Valid @RequestBody HideReviewRequest r) {
        return ReviewView.of(reviews.setHidden(id, r.reason().strip()));
    }

    @PostMapping("/api/v1/admin/reviews/{id}/show")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Admin: put a review back.")
    ReviewView show(@PathVariable UUID id) {
        return ReviewView.of(reviews.setHidden(id, null));
    }

    private static @Nullable Double average(int count, int sum) {
        return count == 0 ? null : Math.round(10.0 * sum / count) / 10.0;
    }

    private static int percent(double rate) {
        return (int) Math.floor(rate * 100);
    }
}
