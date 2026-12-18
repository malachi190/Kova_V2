package com.kova.payments.api;

import com.kova.shared.money.Money;

/** Paying sellers to their bank (SYSTEM.md §10.4). Transfer reference = withdrawal id. */
public interface PayoutGateway {

    enum TransferStatus { SUCCESS, PENDING, FAILED, REVERSED, NOT_FOUND }

    /** Starts a transfer. Calling again with the same reference never pays twice; it reports the first one. */
    TransferStatus transfer(String reference, Money amount, String recipientCode, String reason);

    TransferStatus status(String reference);

    /** Paystack's transfer fee + stamp duty for an amount (SYSTEM.md §11.1). */
    static Money cost(Money amount) {
        long naira = amount.kobo() / 100;
        long fee = naira <= 5_000 ? 10 : naira <= 50_000 ? 25 : 50;
        long stampDuty = naira >= 10_000 ? 50 : 0;
        return Money.ofNaira(fee + stampDuty);
    }

    String name();
}
