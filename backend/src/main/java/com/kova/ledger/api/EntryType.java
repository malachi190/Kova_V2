package com.kova.ledger.api;

/** The kinds of journal entries (SYSTEM.md §10.2). */
public enum EntryType {
    BUYER_PAID,
    RELEASE,
    WITHDRAWAL_REQUESTED,
    WITHDRAWAL_SUCCEEDED,
    WITHDRAWAL_FAILED,
    /** A transfer that succeeded came back (Paystack {@code transfer.reversed}). */
    WITHDRAWAL_REVERSED,
    REFUND_PRICE_ONLY,
    REFUND_FULL_MINUS_PROVIDER_FEE
}
