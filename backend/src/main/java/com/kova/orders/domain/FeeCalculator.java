package com.kova.orders.domain;

import com.kova.shared.money.Money;

/**
 * Kova's service fee (SYSTEM.md §11.1), paid by the buyer as one line:
 * <pre>
 *   Kova fee    = 5% of the first ₦10,000 + 3.5% of the amount above ₦10,000,
 *                 minimum ₦200, rounded UP to the whole naira
 *   service fee = Kova fee + ₦100 payout reserve
 *   buyer pays  = price + service fee   (the vendor receives the full price)
 * </pre>
 * Pure and exact: integer kobo only. The result is snapshotted on the order with {@link #VERSION},
 * so changing these rules never changes an existing order.
 */
public final class FeeCalculator {

    /** Bump when the rules change; stored on each order as {@code fee_version}. */
    public static final int VERSION = 1;

    static final Money TIER_LIMIT = Money.ofNaira(10_000);
    static final Money MINIMUM_FEE = Money.ofNaira(200);
    static final Money PAYOUT_RESERVE = Money.ofNaira(100);

    private FeeCalculator() {
    }

    public record Quote(Money price, Money kovaFee, Money payoutReserve, int version) {

        /** The single line the buyer sees. */
        public Money serviceFee() {
            return kovaFee.plus(payoutReserve);
        }

        public Money total() {
            return price.plus(serviceFee());
        }
    }

    public static Quote quote(Money price) {
        if (price.isZero()) {
            throw new IllegalArgumentException("Price must be above zero");
        }
        long first = Math.min(price.kobo(), TIER_LIMIT.kobo());
        long rest = price.kobo() - first;
        // fee in kobo = first × 5/100 + rest × 35/1000 = (first × 50 + rest × 35) / 1000;
        // in naira that is / 100 more, rounded up to the whole naira.
        long thousandths = Math.addExact(Math.multiplyExact(first, 50), Math.multiplyExact(rest, 35));
        Money fee = Money.ofNaira(Math.ceilDiv(thousandths, 100_000)).max(MINIMUM_FEE);
        return new Quote(price, fee, PAYOUT_RESERVE, VERSION);
    }
}
