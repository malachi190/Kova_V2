package com.kova.shared.ratelimit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Limits a controller method per client IP with the named policy, e.g. {@code @RateLimit("auth")}.
 * For limits per email/phone/user, call {@link RateLimiter#check} in the service instead.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {

    /** Policy name under {@code kova.rate-limits.policies}. */
    String value();
}
