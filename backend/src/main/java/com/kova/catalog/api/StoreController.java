package com.kova.catalog.api;

import com.kova.catalog.infrastructure.ListingSearch;
import com.kova.shared.error.KovaException;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public store pages (SYSTEM.md §15). The listings come from {@code /listings/search?store=…}. */
@RestController
@RequestMapping("/api/v1/stores")
@Tag(name = "Stores", description = "Public seller pages.")
class StoreController {

    record StorePage(UUID id, String name, int completedOrders, long liveListings,
                     @Schema(description = "When the store opened") Instant since) {
    }

    private final VendorDirectory vendors;
    private final ListingSearch search;

    StoreController(VendorDirectory vendors, ListingSearch search) {
        this.vendors = vendors;
        this.search = search;
    }

    @GetMapping("/{id}")
    @Operation(summary = "A verified seller's store. Their listings: GET /listings/search?store={id}.")
    StorePage get(@PathVariable UUID id) {
        VendorSummary v = vendors.find(id).filter(VendorSummary::canSell)
                .orElseThrow(() -> KovaException.notFound("STORE_NOT_FOUND", "That store does not exist."));
        return new StorePage(v.id(), v.storeName(), v.completedOrders(), search.liveCount(id), v.since());
    }
}
