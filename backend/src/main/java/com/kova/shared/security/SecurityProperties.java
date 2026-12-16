package com.kova.shared.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code kova.security.*} settings. The three keys are secrets: env vars in prod, fixed dev values in
 * {@code application-local.yml} and {@code application-test.yml}. Each is base64 of at least 32 random bytes
 * ({@code openssl rand -base64 32}).
 *
 * @param jwtSecret       HMAC-SHA256 key that signs and verifies access tokens
 * @param encryptionKey   AES-256-GCM key for fields stored encrypted (BVN, TOTP secrets)
 * @param hashingKey      HMAC key for values stored hashed (OTP codes, refresh tokens)
 * @param issuer          {@code iss} claim of access tokens
 * @param accessTokenTtl  access token lifetime (SYSTEM.md §8.2: 15 min)
 * @param refreshTokenTtl refresh token lifetime (30 days)
 * @param frontendOrigin  the only origin CORS allows
 */
@ConfigurationProperties("kova.security")
public record SecurityProperties(
        String jwtSecret,
        String encryptionKey,
        String hashingKey,
        @DefaultValue("kova") String issuer,
        @DefaultValue("15m") Duration accessTokenTtl,
        @DefaultValue("30d") Duration refreshTokenTtl,
        @DefaultValue("http://localhost:3000") String frontendOrigin) {
}
