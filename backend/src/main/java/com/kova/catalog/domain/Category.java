package com.kova.catalog.domain;

/**
 * What a listing is. A fixed list for now (owner request 2026-12-17: categories on the home page);
 * an admin-managed tree replaces it in Phase 3 (SYSTEM.md §15). The database CHECK lists the same codes.
 */
public enum Category {
    PHONES_TABLETS("Phones & tablets"),
    ELECTRONICS("Electronics"),
    COMPUTERS("Computers"),
    FASHION("Fashion"),
    BEAUTY("Health & beauty"),
    HOME("Home & furniture"),
    APPLIANCES("Appliances"),
    BABY_KIDS("Babies & kids"),
    SPORTS("Sports & fitness"),
    VEHICLE_PARTS("Vehicle parts"),
    HOBBIES("Books, music & games"),
    OTHER("Other");

    private final String label;

    Category(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
