package com.kova.shared.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import java.time.Duration;

/**
 * Token-bucket rate limiting (Bucket4j) with the buckets stored in Redis, so every API instance shares
 * the same counts. A bucket holds {@code capacity} tokens and refills over {@code period}; each request
 * takes one. Empty bucket → {@link RateLimitedException} (HTTP 429).
 * <p>
 * Redis is not the source of truth for anything here: losing it only resets the counters.
 */
public class RateLimiter {

    private final ProxyManager<String> buckets;
    private final RateLimitProperties properties;

    public RateLimiter(ProxyManager<String> buckets, RateLimitProperties properties) {
        this.buckets = buckets;
        this.properties = properties;
    }

    /**
     * @param policy policy name, e.g. {@code "otp-send"}
     * @param key    who is limited, e.g. an email, phone, user id or IP
     */
    public void check(String policy, String key) {
        if (!properties.enabled()) {
            return;
        }
        RateLimitProperties.Policy p = properties.policy(policy);
        BucketConfiguration config = BucketConfiguration.builder()
                .addLimit(Bandwidth.builder().capacity(p.capacity()).refillGreedy(p.capacity(), p.period()).build())
                .build();
        ConsumptionProbe probe = buckets.builder()
                .build("rl:" + policy + ":" + key, () -> config)
                .tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            long seconds = Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds() + 1);
            throw new RateLimitedException(Duration.ofSeconds(seconds));
        }
    }
}
