package com.kova.catalog.api;

import com.kova.shared.money.Money;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the orders module needs from listings. */
public interface Catalog {

    /** The parts of a listing copied onto an order at placement (SYSTEM.md §9.1). */
    record ListingSnapshot(UUID id, UUID vendorId, String title, Money price, int deliveryDays,
                           @Nullable String coverImageUrl) {
    }

    Optional<ListingSnapshot> find(UUID listingId);

    /**
     * Takes {@code quantity} out of stock in the caller's transaction.
     *
     * @return false if the listing is not live or not enough is left
     */
    boolean reserve(UUID listingId, int quantity);

    /** Puts stock back in the caller's transaction. */
    void release(UUID listingId, int quantity);

    /** Cover photo URLs by listing id, for order lists. */
    Map<UUID, String> coverImages(Collection<UUID> listingIds);
}
