package com.kova.shared.ratelimit;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Named rate-limit policies, {@code kova.rate-limits.policies.<name>.capacity/period}: at most
 * {@code capacity} requests per {@code period}, refilled smoothly. Defaults are in application.yml.
 */
@ConfigurationProperties("kova.rate-limits")
public record RateLimitProperties(@DefaultValue("true") boolean enabled, Map<String, Policy> policies) {

    public record Policy(long capacity, Duration period) {
    }

    public Policy policy(String name) {
        Policy policy = policies == null ? null : policies.get(name);
        if (policy == null) {
            throw new IllegalArgumentException("Unknown rate-limit policy: " + name);
        }
        return policy;
    }
}
