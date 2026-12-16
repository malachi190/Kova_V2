package com.kova.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kova.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RateLimiterIT extends IntegrationTest {

    @Autowired
    RateLimiter limiter;

    @Test
    void blocksOnceTheBucketIsEmptyAndSaysWhenToRetry() {
        String key = UUID.randomUUID().toString();
        limiter.check("test-tight", key);
        limiter.check("test-tight", key);
        assertThatThrownBy(() -> limiter.check("test-tight", key))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.code()).isEqualTo("RATE_LIMITED");
                    assertThat(e.retryAfter().toSeconds()).isPositive();
                });
    }

    @Test
    void keysAreIndependent() {
        String a = UUID.randomUUID().toString();
        limiter.check("test-tight", a);
        limiter.check("test-tight", a);
        assertThatCode(() -> limiter.check("test-tight", UUID.randomUUID().toString())).doesNotThrowAnyException();
    }
}
