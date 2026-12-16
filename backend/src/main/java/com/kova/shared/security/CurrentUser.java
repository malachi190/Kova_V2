package com.kova.shared.security;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** The signed-in user's id, taken from the access token's {@code sub} claim. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** @throws IllegalStateException if called outside an authenticated request */
    public static UUID id() {
        return find().orElseThrow(() -> new IllegalStateException("No authenticated user"));
    }

    public static Optional<UUID> find() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return Optional.of(UUID.fromString(jwt.getToken().getSubject()));
        }
        return Optional.empty();
    }
}
