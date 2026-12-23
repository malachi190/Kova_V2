package com.kova.catalog.api;

/** Events from the catalog module. */
public final class CatalogEvents {

    /** Payload: {@code imageId}, {@code objectKey}. The worker makes the thumbnail. */
    public static final String PHOTO_ADDED = "listing.photo-added";
    /** An admin removed a listing. Payload: {@code listingId}, {@code vendorId}, {@code title}, {@code reason}. */
    public static final String TAKEN_DOWN = "listing.taken-down";
    /** An admin undid a removal; the listing is paused. Payload: {@code listingId}, {@code vendorId}, {@code title}. */
    public static final String RESTORED = "listing.restored";

    private CatalogEvents() {
    }
}
