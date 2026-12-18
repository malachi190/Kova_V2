package com.kova.ledger.api;

import com.kova.shared.money.Money;
import java.util.UUID;

/**
 * The journal entries of SYSTEM.md §10.2, so callers cannot get a debit or credit wrong.
 * P = price, F = Kova fee, R = ₦100 payout reserve, C = Paystack collection fee,
 * W = withdrawal amount, T = transfer fee + stamp duty.
 */
public final class LedgerEntries {

    private LedgerEntries() {
    }

    /** Buyer pays P + F + R; Paystack keeps C; the vendor's P is held in escrow. */
    public static JournalEntry buyerPaid(UUID orderId, UUID vendorId, Money price, Money kovaFee, Money reserve, Money paystackFee) {
        Money charged = price.plus(kovaFee).plus(reserve);
        return JournalEntry.builder(EntryType.BUYER_PAID, orderId.toString(), "buyer-paid:" + orderId)
                .debit(Account.clearing(), charged.minus(paystackFee))
                .debit(Account.providerFeeExpense(), paystackFee)
                .credit(Account.vendorPending(vendorId), price)
                .credit(Account.feeRevenue(), kovaFee)
                .credit(Account.payoutReserve(), reserve)
                .build();
    }

    /** Escrow released: the price moves from Pending to Available. */
    public static JournalEntry release(UUID orderId, UUID vendorId, Money price) {
        return JournalEntry.builder(EntryType.RELEASE, orderId.toString(), "release:" + orderId)
                .debit(Account.vendorPending(vendorId), price)
                .credit(Account.vendorAvailable(vendorId), price)
                .build();
    }

    public static JournalEntry withdrawalRequested(UUID withdrawalId, UUID vendorId, Money amount) {
        return JournalEntry.builder(EntryType.WITHDRAWAL_REQUESTED, withdrawalId.toString(), "withdrawal-requested:" + withdrawalId)
                .debit(Account.vendorAvailable(vendorId), amount)
                .credit(Account.withdrawalPending(vendorId), amount)
                .build();
    }

    /** Paystack paid the vendor W; the transfer fee + stamp duty T comes out of the payout reserve. */
    public static JournalEntry withdrawalSucceeded(UUID withdrawalId, UUID vendorId, Money amount, Money transferCost) {
        return withdrawalSucceeded(withdrawalId, vendorId, amount, transferCost, Money.ZERO);
    }

    /**
     * As above, with T split: what the payout reserve can cover, and the rest from Kova's fee revenue
     * (many small withdrawals can cost more than the ₦100 reserved per order).
     */
    public static JournalEntry withdrawalSucceeded(UUID withdrawalId, UUID vendorId, Money amount, Money fromReserve,
                                                   Money fromRevenue) {
        return JournalEntry.builder(EntryType.WITHDRAWAL_SUCCEEDED, withdrawalId.toString(), "withdrawal-succeeded:" + withdrawalId)
                .debit(Account.withdrawalPending(vendorId), amount)
                .debit(Account.payoutReserve(), fromReserve)
                .debit(Account.feeRevenue(), fromRevenue)
                .credit(Account.clearing(), amount.plus(fromReserve).plus(fromRevenue))
                .build();
    }

    /** A paid-out transfer was reversed: the money is back in Kova's balance and the vendor's Available. */
    public static JournalEntry withdrawalReversed(UUID withdrawalId, UUID vendorId, Money amount) {
        return JournalEntry.builder(EntryType.WITHDRAWAL_REVERSED, withdrawalId.toString(), "withdrawal-reversed:" + withdrawalId)
                .debit(Account.clearing(), amount)
                .credit(Account.vendorAvailable(vendorId), amount)
                .build();
    }

    public static JournalEntry withdrawalFailed(UUID withdrawalId, UUID vendorId, Money amount) {
        return JournalEntry.builder(EntryType.WITHDRAWAL_FAILED, withdrawalId.toString(), "withdrawal-failed:" + withdrawalId)
                .debit(Account.withdrawalPending(vendorId), amount)
                .credit(Account.vendorAvailable(vendorId), amount)
                .build();
    }

    /** Refund of the price only (buyer or vendor cancelled, dispute refund): Kova keeps its fee. */
    public static JournalEntry refundPriceOnly(UUID orderId, UUID vendorId, Money price) {
        return JournalEntry.builder(EntryType.REFUND_PRICE_ONLY, orderId.toString(), "refund:" + orderId)
                .debit(Account.vendorPending(vendorId), price)
                .credit(Account.clearing(), price)
                .build();
    }

    /** Kova's side at fault: everything back except Paystack's collection fee. Kova keeps nothing. */
    public static JournalEntry refundFullMinusProviderFee(UUID orderId, UUID vendorId, Money price, Money kovaFee, Money reserve, Money paystackFee) {
        Money charged = price.plus(kovaFee).plus(reserve);
        return JournalEntry.builder(EntryType.REFUND_FULL_MINUS_PROVIDER_FEE, orderId.toString(), "refund:" + orderId)
                .debit(Account.vendorPending(vendorId), price)
                .debit(Account.feeRevenue(), kovaFee)
                .debit(Account.payoutReserve(), reserve)
                .credit(Account.clearing(), charged.minus(paystackFee))
                .credit(Account.providerFeeExpense(), paystackFee)
                .build();
    }
}
