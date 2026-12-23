package com.kova.catalog.domain;

public enum ListingStatus {
    /** Being written; only the seller sees it. */
    DRAFT,
    /** Live and buyable. */
    ACTIVE,
    /** Hidden by the seller; can go live again. */
    PAUSED,
    /** Live but stock is 0. Goes back to ACTIVE when restocked or a reservation is returned. */
    SOLD_OUT,
    /** Deleted by the seller, or taken down by an admin (then {@code takenDownAt} is set). Kept for old orders. */
    REMOVED
}
