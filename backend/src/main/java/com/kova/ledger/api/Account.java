package com.kova.ledger.api;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One ledger account: a platform account, or a per-vendor one with the vendor profile id as owner. */
public record Account(AccountType type, @Nullable UUID ownerId) {

    public Account {
        if (type.perVendor() != (ownerId != null)) {
            throw new IllegalArgumentException(type + (type.perVendor() ? " needs a vendor id" : " has no owner"));
        }
    }

    public static Account clearing() {
        return new Account(AccountType.PAYSTACK_CLEARING, null);
    }

    public static Account providerFeeExpense() {
        return new Account(AccountType.PROVIDER_FEE_EXPENSE, null);
    }

    public static Account feeRevenue() {
        return new Account(AccountType.PLATFORM_FEE_REVENUE, null);
    }

    public static Account payoutReserve() {
        return new Account(AccountType.PAYOUT_FEE_RESERVE, null);
    }

    public static Account vendorPending(UUID vendorId) {
        return new Account(AccountType.VENDOR_PENDING, vendorId);
    }

    public static Account vendorAvailable(UUID vendorId) {
        return new Account(AccountType.VENDOR_AVAILABLE, vendorId);
    }

    public static Account withdrawalPending(UUID vendorId) {
        return new Account(AccountType.WITHDRAWAL_PENDING, vendorId);
    }
}
