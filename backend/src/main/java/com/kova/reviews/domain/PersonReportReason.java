package com.kova.reviews.domain;

public enum PersonReportReason {
    SCAM,
    /** Asked to be paid outside Kova. */
    OFF_KOVA_PAYMENT,
    FAKE_ITEMS,
    ABUSE,
    OTHER,
    /** Filed by Kova itself, never by a person: lost several disputes. */
    LOST_DISPUTES
}
