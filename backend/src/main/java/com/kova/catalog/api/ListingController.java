package com.kova.catalog.api;

import com.kova.catalog.api.ListingDtos.ListingDetail;
import com.kova.catalog.api.ListingDtos.ListingPage;
import com.kova.catalog.application.ListingService;
import com.kova.catalog.domain.Listing;
import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public: anyone can browse. Sellers browse and buy like everyone else. */
@RestController
@RequestMapping("/api/v1/listings")
@Tag(name = "Listings", description = "Browse live listings. Public.")
class ListingController {

    static final int MAX_PAGE = 48;

    private final ListingService listings;

    ListingController(ListingService listings) {
        this.listings = listings;
    }

    @GetMapping
    @Operation(summary = "Newest live listings first. Page with the returned cursor.")
    ListingPage newest(@RequestParam(required = false) @Nullable String cursor,
                       @RequestParam(defaultValue = "24") int limit) {
        int size = Math.clamp(limit, 1, MAX_PAGE);
        Instant afterTime = null;
        UUID afterId = null;
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|");
                afterTime = Instant.parse(parts[0]);
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException e) {
                throw KovaException.badRequest("BAD_CURSOR", "That page link is not valid.");
            }
        }
        List<Listing> page = listings.newest(afterTime, afterId, size);
        String next = null;
        if (page.size() == size) {
            Listing last = page.getLast();
            next = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString((last.publishedAt() + "|" + last.id()).getBytes(StandardCharsets.UTF_8));
        }
        return new ListingPage(page.stream().map(l -> ListingDtos.card(l, listings)).toList(), next);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One listing. Drafts are visible only to their seller.")
    ListingDetail get(@PathVariable UUID id) {
        return ListingDtos.detail(listings.view(id, CurrentUser.find().orElse(null)), listings);
    }
}
