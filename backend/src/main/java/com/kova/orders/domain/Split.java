package com.kova.orders.domain;

import java.math.BigInteger;

/**
 * Divides one amount over several orders in proportion to their totals (SYSTEM.md §11.4): Paystack charges
 * one fee for a cart paid once, and each order books its share. The parts always add up to the amount
 * exactly; the kobo lost to rounding down go to the first parts, one each.
 */
public final class Split {

    private Split() {
    }

    public static long[] byWeight(long amount, long[] weights) {
        BigInteger sum = BigInteger.ZERO;
        for (long w : weights) {
            if (w <= 0) {
                throw new IllegalArgumentException("Weights must be above zero");
            }
            sum = sum.add(BigInteger.valueOf(w));
        }
        long[] parts = new long[weights.length];
        long left = amount;
        for (int i = 0; i < weights.length; i++) {
            // BigInteger: ₦ billions × ₦ billions in kobo does not fit a long
            parts[i] = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(weights[i])).divide(sum).longValueExact();
            left -= parts[i];
        }
        for (int i = 0; left > 0; i++, left--) {
            parts[i]++;
        }
        return parts;
    }
}
