package com.kova.identity.application;

import com.kova.identity.domain.OtpPurpose;
import com.kova.notifications.api.Notifier;
import com.kova.shared.crypto.SecretHasher;
import com.kova.shared.ratelimit.RateLimiter;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

/**
 * One-time codes (SYSTEM.md §8.2): 6 digits, valid 10 minutes, at most 5 wrong guesses, sending rate
 * limited. Only an HMAC of the code is kept, in Redis, under {@code otp:<purpose>:<subject>}; a new
 * code replaces the old one. Redis is fine here: losing it only means asking for a new code.
 */
@Service
public class OtpService {

    static final int LENGTH = 6;

    /**
     * Check-and-count in one atomic step, so parallel guesses cannot exceed the limit.
     * Returns 1 = match (key deleted), 0 = wrong, -1 = no code or attempts used up (key deleted).
     */
    private static final RedisScript<Long> VERIFY = RedisScript.of("""
            local hash = redis.call('HGET', KEYS[1], 'h')
            if not hash then return -1 end
            local attempts = redis.call('HINCRBY', KEYS[1], 'a', 1)
            if attempts > tonumber(ARGV[2]) then redis.call('DEL', KEYS[1]) return -1 end
            if hash == ARGV[1] then redis.call('DEL', KEYS[1]) return 1 end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final SecretHasher hasher;
    private final RateLimiter rateLimiter;
    private final Notifier notifier;
    private final IdentityProperties properties;

    public OtpService(StringRedisTemplate redis, SecretHasher hasher, RateLimiter rateLimiter, Notifier notifier,
                      IdentityProperties properties) {
        this.redis = redis;
        this.hasher = hasher;
        this.rateLimiter = rateLimiter;
        this.notifier = notifier;
        this.properties = properties;
    }

    public Duration ttl() {
        return properties.otpTtl();
    }

    public void sendByEmail(OtpPurpose purpose, String subject, String email) {
        String code = issue(purpose, subject);
        notifier.sendOtpEmail(email, code, purpose.description(), properties.otpTtl());
    }

    public void sendBySms(OtpPurpose purpose, String subject, String phoneE164) {
        String code = issue(purpose, subject);
        notifier.sendOtpSms(phoneE164, code, properties.otpTtl());
    }

    /** @throws AuthException {@code INVALID_CODE} if wrong, expired, or out of attempts */
    public void verify(OtpPurpose purpose, String subject, String code) {
        if (code == null || !code.matches("\\d{" + LENGTH + "}")) {
            throw AuthException.invalidCode();
        }
        Long result = redis.execute(VERIFY, List.of(key(purpose, subject)),
                hasher.hash("otp", purpose.name(), subject, code), String.valueOf(properties.otpMaxAttempts()));
        if (result == null || result != 1L) {
            throw AuthException.invalidCode();
        }
    }

    private String issue(OtpPurpose purpose, String subject) {
        rateLimiter.check("otp-send", purpose.name() + ":" + subject);
        String code = SecretHasher.randomDigits(LENGTH);
        String key = key(purpose, subject);
        redis.delete(key);
        redis.opsForHash().putAll(key, Map.of("h", hasher.hash("otp", purpose.name(), subject, code), "a", "0"));
        redis.expire(key, properties.otpTtl());
        return code;
    }

    private static String key(OtpPurpose purpose, String subject) {
        return "otp:" + purpose.name() + ":" + subject;
    }
}
