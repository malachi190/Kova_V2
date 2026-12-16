package com.kova.shared.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void convertsNairaToKobo() {
        assertThat(Money.ofNaira(25_000).kobo()).isEqualTo(2_500_000);
        assertThat(Money.ofKobo(2_512_550).toNaira()).isEqualByComparingTo(new BigDecimal("25125.50"));
    }

    @Test
    void neverNegative() {
        assertThatThrownBy(() -> Money.ofKobo(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.ofNaira(1).minus(Money.ofNaira(2))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void overflowFailsLoudly() {
        assertThatThrownBy(() -> Money.ofKobo(Long.MAX_VALUE).plus(Money.ofKobo(1))).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void formatsAsNaira() {
        assertThat(Money.ofKobo(2_612_500)).hasToString("₦26,125.00");
        assertThat(Money.ZERO).hasToString("₦0.00");
    }

    @Test
    void comparesByAmount() {
        assertThat(Money.ofNaira(5).isGreaterThan(Money.ofNaira(4))).isTrue();
        assertThat(Money.ofNaira(5).max(Money.ofNaira(9))).isEqualTo(Money.ofNaira(9));
        assertThat(Money.ofNaira(5).min(Money.ofNaira(9))).isEqualTo(Money.ofNaira(5));
    }

    @Property
    void plusThenMinusIsIdentity(@ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long a,
                                 @ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long b) {
        Money x = Money.ofKobo(a);
        Money y = Money.ofKobo(b);
        assertThat(x.plus(y).minus(y)).isEqualTo(x);
    }

    @Property
    void additionIsCommutative(@ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long a,
                               @ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long b) {
        assertThat(Money.ofKobo(a).plus(Money.ofKobo(b))).isEqualTo(Money.ofKobo(b).plus(Money.ofKobo(a)));
    }
}
