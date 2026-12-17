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

    enum Result { POSTED, DUPLICATE }
}
