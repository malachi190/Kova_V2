package com.kova.identity.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code kova.identity.*}. Defaults follow SYSTEM.md §8.2.
 *
 * @param otpTtl           how long a one-time code is valid
 * @param otpMaxAttempts   wrong guesses allowed before the code is thrown away
 * @param maxFailedLogins  wrong passwords before the account locks
 * @param lockDuration     how long the lock lasts
 * @param totpIssuer       name shown in the admin's authenticator app
 */
@ConfigurationProperties("kova.identity")
public record IdentityProperties(
        @DefaultValue("10m") Duration otpTtl,
        @DefaultValue("5") int otpMaxAttempts,
        @DefaultValue("5") int maxFailedLogins,
        @DefaultValue("15m") Duration lockDuration,
        @DefaultValue("Kova") String totpIssuer) {
}
