package com.kova.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Random;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class SplitTest {

    @Test
    void sharesAreProportionalAndTheLeftoverKoboGoFirst() {
        assertThat(Split.byWeight(100, new long[] {1, 1, 1})).containsExactly(34, 33, 33);
        assertThat(Split.byWeight(1_000, new long[] {300, 700})).containsExactly(300, 700);
        assertThat(Split.byWeight(500, new long[] {42})).containsExactly(500);
        assertThat(Split.byWeight(0, new long[] {5, 5})).containsExactly(0, 0);
    }

    @Test
    void alwaysAddsUpEvenWithHugeAmounts() {
        Random random = new Random(7);
        for (int run = 0; run < 2_000; run++) {
            long[] weights = random.longs(1 + random.nextInt(8), 1, 1_000_000_000_000L).toArray();
            long sum = LongStream.of(weights).sum();
            long amount = random.nextLong(sum + 1);
            long[] parts = Split.byWeight(amount, weights);
            assertThat(LongStream.of(parts).sum()).isEqualTo(amount);
            for (int i = 0; i < parts.length; i++) {
                assertThat(parts[i]).isBetween(0L, weights[i]); // a fee share never exceeds its order's total
            }
        }
    }

    @Test
    void refusesAWeightOfZero() {
        assertThatThrownBy(() -> Split.byWeight(1, new long[] {0, 1})).isInstanceOf(IllegalArgumentException.class);
    }
}
