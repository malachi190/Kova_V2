package com.kova.payments.api;

import com.kova.shared.money.Money;

/** Paystack's local collection fee: 1.5% + ₦100 (the ₦100 waived under ₦2,500), capped at ₦2,000. */
public final class PaystackFees {

    private PaystackFees() {
    }

    public static Money collection(Money amount) {
        long kobo = Math.ceilDiv(amount.kobo() * 15, 1000);
        if (amount.kobo() >= 250_000) {
            kobo += 10_000;
        }
        return Money.ofKobo(Math.min(kobo, 200_000));
    }
}
