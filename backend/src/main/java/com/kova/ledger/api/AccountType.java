package com.kova.ledger.api;

/**
 * Ledger accounts (SYSTEM.md §10.1). Each has a normal side: the side that increases it.
 * Balances are kept on that side and may never go below zero.
 */
public enum AccountType {
    /** Money sitting in Kova's Paystack balance. Asset. */
    PAYSTACK_CLEARING(Side.DEBIT, false),
    /** Paystack's collection fees Kova paid. Expense. */
    PROVIDER_FEE_EXPENSE(Side.DEBIT, false),
    /** Kova's fee. Revenue. */
    PLATFORM_FEE_REVENUE(Side.CREDIT, false),
    /** The ₦100 per order that pays for transfer fees and stamp duty. */
    PAYOUT_FEE_RESERVE(Side.CREDIT, false),
    /** A vendor's paid orders still in escrow (wallet: Pending). */
    VENDOR_PENDING(Side.CREDIT, true),
    /** A vendor's released money (wallet: Available). */
    VENDOR_AVAILABLE(Side.CREDIT, true),
    /** A vendor's withdrawal in progress (wallet: Processing). */
    WITHDRAWAL_PENDING(Side.CREDIT, true);

    private final Side normalSide;
    private final boolean perVendor;

    AccountType(Side normalSide, boolean perVendor) {
        this.normalSide = normalSide;
        this.perVendor = perVendor;
    }

    public Side normalSide() {
        return normalSide;
    }

    public boolean perVendor() {
        return perVendor;
    }

    public enum Side { DEBIT, CREDIT }
}
