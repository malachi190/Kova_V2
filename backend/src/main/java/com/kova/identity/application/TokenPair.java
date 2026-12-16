package com.kova.identity.application;

import java.time.Instant;

/** What a successful sign-in or refresh returns. */
public record TokenPair(String accessToken, Instant accessTokenExpiresAt,
                        String refreshToken, Instant refreshTokenExpiresAt) {
}
