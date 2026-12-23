package com.kova.catalog.domain;

public enum ReportReason {
    SCAM,
    /** Not allowed on Kova. */
    PROHIBITED,
    FAKE,
    /** Wrong price, photos or description. */
    MISLEADING,
    OFFENSIVE,
    OTHER
}
