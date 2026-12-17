package com.kova.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kova.shared.money.Money;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FeeCalculatorTest {

    @Test
    void systemMdExample() {
        // SYSTEM.md §11.1: ₦25,000 item → Kova fee ₦1,025 + ₦100 = ₦1,125 → buyer pays ₦26,125
        FeeCalculator.Quote q = FeeCalculator.quote(Money.ofNaira(25_000));
        assertThat(q.kovaFee()).isEqualTo(Money.ofNaira(1_025));
        assertThat(q.serviceFee()).isEqualTo(Money.ofNaira(1_125));
        assertThat(q.total()).isEqualTo(Money.ofNaira(26_125));
        assertThat(q.version()).isEqualTo(FeeCalculator.VERSION);
    }

    @ParameterizedTest(name = "₦{0} → Kova fee ₦{1}")
    @CsvSource({
            "1,        200",   // minimum
            "4000,     200",   // 5% = ₦200 exactly
            "4001,     201",   // ₦200.05 rounds up
            "10000,    500",   // top of the 5% tier
            "10001,    501",   // ₦500.035 rounds up
            "100000,  3650",   // 500 + 3.5% × 90,000
            "1000000, 35150",  // 500 + 3.5% × 990,000
    })
    void tiersMinimumAndRoundingUp(long priceNaira, long feeNaira) {
        assertThat(FeeCalculator.quote(Money.ofNaira(priceNaira)).kovaFee()).isEqualTo(Money.ofNaira(feeNaira));
    }

    @Test
    void koboPricesAreRoundedUpToo() {
        // ₦4,000.01 → 5% = ₦200.0005 → ₦201
        assertThat(FeeCalculator.quote(Money.ofKobo(400_001)).kovaFee()).isEqualTo(Money.ofNaira(201));
    }

    @Test
    void zeroPriceIsRejected() {
        assertThatThrownBy(() -> FeeCalculator.quote(Money.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Property
    void feeIsWholeNairaAtLeastTheMinimumAndNeverBelowTheExactRate(@ForAll @LongRange(min = 1, max = 10_000_000_000L) long kobo) {
        FeeCalculator.Quote q = FeeCalculator.quote(Money.ofKobo(kobo));
        long fee = q.kovaFee().kobo();
        assertThat(fee % 100).isZero();
        assertThat(fee).isGreaterThanOrEqualTo(20_000);
        // exact fee × 1000 ≤ charged fee × 1000 < exact fee × 1000 + one naira (100,000 thousandths of a kobo)
        long first = Math.min(kobo, 1_000_000);
        long exactThousandths = first * 50 + (kobo - first) * 35;
        assertThat(fee * 1000).isGreaterThanOrEqualTo(exactThousandths);
        if (fee > 20_000) {
            assertThat(fee * 1000 - exactThousandths).isLessThan(100_000);
        }
        assertThat(q.payoutReserve()).isEqualTo(Money.ofNaira(100));
        assertThat(q.total()).isEqualTo(Money.ofKobo(kobo).plus(q.kovaFee()).plus(q.payoutReserve()));
    }

    @Property
    void aHigherPriceNeverHasALowerFee(@ForAll @LongRange(min = 1, max = 1_000_000_000L) long a,
                                       @ForAll @LongRange(min = 0, max = 1_000_000_000L) long extra) {
        assertThat(FeeCalculator.quote(Money.ofKobo(a + extra)).kovaFee())
                .isGreaterThanOrEqualTo(FeeCalculator.quote(Money.ofKobo(a)).kovaFee());
    }
}
