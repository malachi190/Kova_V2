package com.kova.ledger.api;

import com.kova.shared.money.Money;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The only way money moves in Kova (SYSTEM.md §10). */
public interface Ledger {

    /**
     * Posts an entry and updates balances, inside the caller's transaction (it must have one).
     *
     * @return {@link Result#DUPLICATE} if an entry with the same idempotency key already exists (nothing changes)
     * @throws InsufficientBalanceException if any account would go below zero (the transaction must roll back)
     */
    Result post(JournalEntry entry);

    Money balance(Account account);

    /** One line of a vendor's statement: what happened to one of their accounts. */
    record Movement(java.time.Instant at, EntryType type, String reference, AccountType account, long changeKobo) {
    }

    /** Newest first: every change to the vendor's Pending, Available and Processing balances. */
    java.util.List<Movement> statement(java.util.UUID vendorId, int limit);

    /** Sum of the balances of every account of this type (e.g. all vendors' pending money). */
    Money total(AccountType type);

    /** Total debited in entries of this type posted in [from, to): for BUYER_PAID, what buyers were charged. */
    Money debited(EntryType type, java.time.Instant from, java.time.Instant to);

    /**
     * Self-checks for the nightly reconciliation: all debits equal all credits, and each stored balance
     * equals what its journal lines add up to. Empty = healthy.
     */
    java.util.List<String> invariantProblems();

    enum Result { POSTED, DUPLICATE }

    // ---- Escrow overview (admin) ---------------------------------------------------------------

    /**
     * Where sellers' money is right now, and where it has gone so far.
     *
     * @param held               paid orders not released yet (all VENDOR_PENDING)
     * @param available          released, still in sellers' wallets (all VENDOR_AVAILABLE)
     * @param processing         withdrawals on their way to banks (all WITHDRAWAL_PENDING)
     * @param paidOut            reached sellers' banks, ever (successful withdrawals minus reversed ones)
     * @param released           moved out of escrow to sellers, ever (RELEASE entries)
     * @param refunded           taken out of escrow back to buyers, ever (item price of refunds)
     * @param feeRevenue         Kova's fees kept so far (PLATFORM_FEE_REVENUE)
     * @param paystackBalance    what the books say is in Kova's Paystack balance (PAYSTACK_CLEARING)
     */
    record EscrowTotals(Money held, Money available, Money processing, Money paidOut, Money released, Money refunded,
                        Money feeRevenue, Money paystackBalance) {
    }

    /** Which sellers to list, and what to sort them by (largest first). ALL sorts by what Kova owes them in total. */
    enum SellerMoneyFilter { ALL, HELD, AVAILABLE, PROCESSING, PAID_OUT }

    /** One seller's money. {@code owed} = held + available + processing. */
    record SellerMoney(UUID vendorId, Money held, Money available, Money processing, Money paidOut,
                       Money released, Money owed) {

        /** The value the list is sorted by, for the next-page cursor. */
        public long sortValue(SellerMoneyFilter filter) {
            return switch (filter) {
                case ALL -> owed.kobo();
                case HELD -> held.kobo();
                case AVAILABLE -> available.kobo();
                case PROCESSING -> processing.kobo();
                case PAID_OUT -> paidOut.kobo();
            };
        }
    }

    EscrowTotals escrowTotals();

    /**
     * Sellers with money in Kova's books, largest first by the filter's amount (only those with more
     * than zero of it, except ALL). Continues after ({@code afterValue}, {@code afterVendor}) when given.
     *
     * @param onlyVendors restrict to these sellers (e.g. a store-name search); null = everyone
     * @return up to {@code limit} rows
     */
    List<SellerMoney> sellerMoney(SellerMoneyFilter filter, @Nullable Collection<UUID> onlyVendors, @Nullable Long afterValue,
                                  @Nullable UUID afterVendor, int limit);
}
