package com.kova.wallet.domain;

public enum WithdrawalStatus {
    /** Over ₦500,000: waits for an admin. */
    AWAITING_APPROVAL,
    /** Ready; the worker starts the transfer. */
    QUEUED,
    /** Transfer sent; waiting for Paystack's answer. */
    PROCESSING,
    SUCCEEDED,
    /** Transfer failed; the money is back in Available. */
    FAILED,
    /** An admin said no; the money is back in Available. */
    REJECTED,
    /** Paid out, then returned by the bank; the money is back in Available. */
    REVERSED;

    public boolean open() {
        return this == AWAITING_APPROVAL || this == QUEUED || this == PROCESSING;
    }
}
