package com.kova.vendor.domain;

public enum BankStatus {
    NONE,
    /** Being checked right now (inside the request that set it). */
    PENDING,
    VERIFIED
}
