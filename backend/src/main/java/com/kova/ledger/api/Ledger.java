package com.kova.ledger.api;

import com.kova.shared.money.Money;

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
}
