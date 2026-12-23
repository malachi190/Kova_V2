package com.kova.catalog.api;

import com.kova.catalog.application.CategoryService;
import com.kova.catalog.application.ListingService;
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
            @Nullable @Size(max = 60) @Schema(description = "A category slug from /listings/categories, as specific as "
                    + "the tree goes (a subcategory where there are any). Defaults to other") String category,
            @NotBlank @Size(max = 60) String city,
            @NotBlank @Size(max = 40) String state) {

        Listing.Details details(UUID categoryId) {
            return new Listing.Details(title, description, Money.ofKobo(priceKobo), stock, deliveryDays, condition,
                    categoryId, city, state);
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

    public record Photo(UUID id, String url,
                        @Schema(description = "Small version for lists; the same as url until it is made") String thumbUrl) {
    }

    public record StoreView(UUID id, String name, int completedOrders) {
    }

    /** Where a listing sits in the category tree. Parent fields are null for a top-level category. */
    public record CategoryRef(String slug, String name, @Nullable String parentSlug, @Nullable String parentName) {

        static CategoryRef of(UUID id, CategoryService categories) {
            CategoryService.Node n = categories.byId(id);
            CategoryService.Node parent = categories.parentOf(n);
            return new CategoryRef(n.slug(), n.name(), parent == null ? null : parent.slug(), parent == null ? null : parent.name());
        }
    }

    /** A card in the grid. */
    public record ListingCard(UUID id, String title, long priceKobo, ListingStatus status, ItemCondition condition,
                              CategoryRef category, String city, String state, @Nullable String coverUrl, @Nullable Instant publishedAt) {
    }

    public record ListingPage(List<ListingCard> items,
                              @Nullable @Schema(description = "Pass as ?cursor= for the next page; null at the end") String nextCursor) {
    }

    /** The full listing page (buyers) and the edit view (its seller). */
    public record ListingDetail(UUID id, UUID vendorId, StoreView store, String title, String description,
                                long priceKobo, int stock, int deliveryDays, ItemCondition condition, CategoryRef category, String city,
                                String state, ListingStatus status, List<Photo> photos, @Nullable Instant publishedAt,
                                Instant updatedAt) {
    }

    static ListingCard card(Listing l, ListingService service) {
        return new ListingCard(l.id(), l.title(), l.price().kobo(), l.status(), l.condition(), CategoryRef.of(l.categoryId(), service.categories()), l.city(), l.state(),
                l.images().isEmpty() ? null : service.thumbUrl(l.images().getFirst()), l.publishedAt());
    }

    static ListingDetail detail(Listing l, ListingService service) {
        VendorSummary v = service.vendor(l.vendorId()).orElseThrow();
        return new ListingDetail(l.id(), l.vendorId(), new StoreView(v.id(), v.storeName(), v.completedOrders()),
                l.title(), l.description(), l.price().kobo(), l.stock(), l.deliveryDays(), l.condition(), CategoryRef.of(l.categoryId(), service.categories()), l.city(),
                l.state(), l.status(),
                l.images().stream().map(i -> new Photo(i.id(), service.imageUrl(i), service.thumbUrl(i))).toList(),
                l.publishedAt(), l.updatedAt());
    }

    public record SubcategoryView(String slug, String name, long liveListings) {
    }

    /** A top-level category; {@code liveListings} includes its subcategories'. */
    public record CategoryView(String slug, String name, String icon, long liveListings, List<SubcategoryView> subcategories) {
    }

    /** {@code total} only on the first page; {@code nextCursor} null on the last page. */
    public record SearchPage(List<ListingCard> items, @Nullable Long total, @Nullable String nextCursor) {
    }
}
