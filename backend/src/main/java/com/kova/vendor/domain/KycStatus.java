package com.kova.vendor.domain;

/** {@code UNVERIFIED → PENDING → VERIFIED / REJECTED}. A vendor must be VERIFIED before listing anything. */
public enum KycStatus {
    UNVERIFIED,
    PENDING,
    VERIFIED,
    REJECTED
}
