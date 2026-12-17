package com.kova.disputes.domain;

public enum DisputeStatus {
    /** Seller has 48 h to respond. */
    AWAITING_SELLER,
    /** Seller responded or the 48 h passed: an admin decides. */
    AWAITING_ADMIN,
    RESOLVED
}
