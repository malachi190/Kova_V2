package com.kova.ledger.api;

/** A posting would make a balance negative. A bug or a race upstream: the whole transaction rolls back. */
public class InsufficientBalanceException extends RuntimeException {

    public InsufficientBalanceException(Account account, long balance, long change) {
        super(account.type() + (account.ownerId() == null ? "" : " of " + account.ownerId())
                + " would go below zero: balance " + balance + " kobo, change " + change);
    }
}
