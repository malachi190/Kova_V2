package com.kova.shared.ratelimit;

import com.kova.shared.error.KovaException;
import java.time.Duration;
import org.springframework.http.HttpStatus;

/** 429 with a {@code Retry-After} header (seconds). */
public class RateLimitedException extends KovaException {

    private final Duration retryAfter;

    public RateLimitedException(Duration retryAfter) {
        super(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many attempts. Try again in a moment.");
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
