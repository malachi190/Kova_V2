package com.kova.vendor.domain;

/** {@code NEW} until 5 completed orders, then {@code STANDARD}. NEW vendors have lower limits (SYSTEM.md §11.2). */
public enum VendorTier {
    NEW,
    STANDARD
}
