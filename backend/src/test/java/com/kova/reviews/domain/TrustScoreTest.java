package com.kova.reviews.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TrustScoreTest {

    /** completed, shipped, on time, not shipped, disputes lost, reviews, rating sum */
    private static TrustScore of(int completed, int shipped, int onTime, int notShipped, int lost, int reviews, int sum) {
        return new TrustScore(completed, shipped, onTime, notShipped, lost, reviews, sum);
    }

    @Test
    void noScoreWithoutHistory() {
        assertThat(of(0, 0, 0, 0, 0, 0, 0).score()).isNull();
        assertThat(of(4, 4, 4, 0, 0, 4, 20).score()).isNull();
        assertThat(of(4, 4, 4, 0, 0, 4, 20).trusted()).isFalse();
    }

    @Test
    void aStrongRecordEarnsTheBadge() {
        TrustScore t = of(20, 20, 20, 0, 0, 10, 50);
        assertThat(t.score()).isEqualTo(97); // 40 × (70/15 − 1)/4 + 30 + 20 + 10
        assertThat(t.trusted()).isTrue();
    }

    @Test
    void aWeakSpotBlocksTheBadgeHoweverHighTheRest() {
        assertThat(of(20, 20, 17, 0, 0, 10, 50).trusted()).as("ships late").isFalse();
        assertThat(of(20, 18, 18, 3, 0, 10, 50).trusted()).as("doesn't ship").isFalse();
        assertThat(of(20, 22, 22, 0, 2, 10, 50).trusted()).as("loses disputes").isFalse();
        assertThat(of(20, 20, 20, 0, 0, 2, 10).trusted()).as("too few reviews").isFalse();
        assertThat(of(9, 9, 9, 0, 0, 9, 45).trusted()).as("too few orders").isFalse();
    }

    @Test
    void oneBadReviewDoesNotSinkASmallSeller() {
        assertThat(of(5, 5, 5, 0, 0, 1, 1).score()).isEqualTo(78);
    }

    @Test
    void theWorstRecordScoresNearZero() {
        assertThat(of(5, 5, 0, 5, 5, 50, 50).score()).isBetween(0, 10);
    }
}
