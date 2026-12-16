package com.kova.shared.money;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * An amount of Nigerian naira, held as whole kobo (₦1 = 100 kobo).
 * Never negative. Stored in the database as {@code BIGINT} kobo. No floating point anywhere.
 */
public record Money(long kobo) implements Comparable<Money> {

    public static final Money ZERO = new Money(0);
    private static final long KOBO_PER_NAIRA = 100;

    public Money {
        if (kobo < 0) {
            throw new IllegalArgumentException("Money cannot be negative: " + kobo + " kobo");
        }
    }

    public static Money ofKobo(long kobo) {
        return new Money(kobo);
    }

    public static Money ofNaira(long naira) {
        return new Money(Math.multiplyExact(naira, KOBO_PER_NAIRA));
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(kobo, other.kobo));
    }

    /** @throws IllegalArgumentException if the result would be negative */
    public Money minus(Money other) {
        return new Money(Math.subtractExact(kobo, other.kobo));
    }

    public Money times(long factor) {
        return new Money(Math.multiplyExact(kobo, factor));
    }

    public boolean isZero() {
        return kobo == 0;
    }

    public boolean isGreaterThan(Money other) {
        return kobo > other.kobo;
    }

    public boolean isLessThan(Money other) {
        return kobo < other.kobo;
    }

    public Money max(Money other) {
        return kobo >= other.kobo ? this : other;
    }

    public Money min(Money other) {
        return kobo <= other.kobo ? this : other;
    }

    /** Exact naira value, e.g. 2512550 kobo → 25125.50. For display and APIs only. */
    public BigDecimal toNaira() {
        return BigDecimal.valueOf(kobo, 2);
    }

    @Override
    public int compareTo(Money other) {
        return Long.compare(kobo, other.kobo);
    }

    /** "₦25,125.50" */
    @Override
    public String toString() {
        NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-NG"));
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return "₦" + format.format(toNaira());
    }
}
