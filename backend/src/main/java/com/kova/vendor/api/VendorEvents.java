package com.kova.vendor.api;

/**
 * Events from the vendor module about payout accounts. Payload: {@code changeId}, {@code vendorId},
 * {@code userId}, {@code bankName}, {@code account} (masked), {@code oldBankName}, {@code oldAccount} and
 * {@code reason} when rejected. The owner is emailed every time, in case it wasn't them.
 */
public final class VendorEvents {

    public static final String PAYOUT_CHANGE_REQUESTED = "vendor.payout-change-requested";
    public static final String PAYOUT_CHANGE_APPROVED = "vendor.payout-change-approved";
    public static final String PAYOUT_CHANGE_REJECTED = "vendor.payout-change-rejected";

    private VendorEvents() {
    }
}
