package com.kova.catalog.api;

import com.kova.catalog.application.ListingService;
import com.kova.catalog.domain.Category;
import com.kova.catalog.domain.ItemCondition;
import com.kova.catalog.domain.Listing;
import com.kova.catalog.domain.ListingStatus;
import com.kova.shared.money.Money;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Money is always whole kobo ({@code …Kobo}); the frontend formats it. */
public final class ListingDtos {

    private ListingDtos() {
    }

    public record ListingRequest(
            @NotBlank @Size(min = 3, max = 80) String title,
            @NotBlank @Size(max = 4000) String description,
            @Min(10_000) @Max(10_000_000_000L) @Schema(description = "Kobo. ₦100 to ₦100,000,000") long priceKobo,
            @Min(0) @Max(10_000) int stock,
            @Min(1) @Max(14) @Schema(description = "Days the seller has to ship after payment") int deliveryDays,
            @NotNull ItemCondition condition,
            @Nullable @Schema(description = "Defaults to OTHER") Category category,
            @NotBlank @Size(max = 60) String city,
            @NotBlank @Size(max = 40) String state) {

        Listing.Details details() {
            return new Listing.Details(title, description, Money.ofKobo(priceKobo), stock, deliveryDays, condition,
                    category == null ? Category.OTHER : category, city, state);
        }
    }

    public record PhotoUploadRequest(@NotBlank String contentType,
                                     @Min(1) @Schema(description = "File size in bytes, up to 5 MB") long size) {
    }

    public record PhotoUploadResponse(String key, String uploadUrl, String contentType,
                                      @Schema(description = "Seconds the URL stays valid") long expiresInSeconds) {
    }

    public record AttachPhotoRequest(@NotBlank @Size(max = 300) String key) {
    }

    public record Photo(UUID id, String url) {
    }

    public record StoreView(UUID id, String name, int completedOrders) {
    }

    /** A card in the grid. */
    public record ListingCard(UUID id, String title, long priceKobo, ListingStatus status, ItemCondition condition,
                              Category category, String city, String state, @Nullable String coverUrl, @Nullable Instant publishedAt) {
    }

    public record ListingPage(List<ListingCard> items,
                              @Nullable @Schema(description = "Pass as ?cursor= for the next page; null at the end") String nextCursor) {
    }

    /** The full listing page (buyers) and the edit view (its seller). */
    public record ListingDetail(UUID id, UUID vendorId, StoreView store, String title, String description,
                                long priceKobo, int stock, int deliveryDays, ItemCondition condition, Category category, String city,
                                String state, ListingStatus status, List<Photo> photos, @Nullable Instant publishedAt,
                                Instant updatedAt) {
    }

    static ListingCard card(Listing l, ListingService service) {
        return new ListingCard(l.id(), l.title(), l.price().kobo(), l.status(), l.condition(), l.category(), l.city(), l.state(),
                l.images().isEmpty() ? null : service.imageUrl(l.images().getFirst()), l.publishedAt());
    }

    static ListingDetail detail(Listing l, ListingService service) {
        VendorSummary v = service.vendor(l.vendorId()).orElseThrow();
        return new ListingDetail(l.id(), l.vendorId(), new StoreView(v.id(), v.storeName(), v.completedOrders()),
                l.title(), l.description(), l.price().kobo(), l.stock(), l.deliveryDays(), l.condition(), l.category(), l.city(),
                l.state(), l.status(),
                l.images().stream().map(i -> new Photo(i.id(), service.imageUrl(i))).toList(),
                l.publishedAt(), l.updatedAt());
    }

    public record CategoryView(Category code, String label, long liveListings) {
    }

    /** {@code total} only on the first page; {@code nextCursor} null on the last page. */
    public record SearchPage(List<ListingCard> items, @Nullable Long total, @Nullable String nextCursor) {
    }
}
