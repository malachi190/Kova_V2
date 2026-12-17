package com.kova.wallet.api;

/** Events from the wallet module. Payload: {@code withdrawalId}, {@code vendorId}, {@code amountKobo}, maybe {@code reason}. */
public final class WalletEvents {

    /** Worker starts the transfer. */
    public static final String WITHDRAWAL_QUEUED = "wallet.withdrawal-queued";
    public static final String WITHDRAWAL_AWAITING_APPROVAL = "wallet.withdrawal-awaiting-approval";
    public static final String WITHDRAWAL_SUCCEEDED = "wallet.withdrawal-succeeded";
    public static final String WITHDRAWAL_FAILED = "wallet.withdrawal-failed";
    public static final String WITHDRAWAL_REJECTED = "wallet.withdrawal-rejected";
    public static final String WITHDRAWAL_REVERSED = "wallet.withdrawal-reversed";

    private WalletEvents() {
    }
}
