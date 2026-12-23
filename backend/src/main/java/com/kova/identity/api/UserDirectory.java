package com.kova.identity.api;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Read-only view of users for other modules. They keep only the user id, never a copy of the user. */
public interface UserDirectory {

    record UserSummary(UUID id, String email, @Nullable String phone, boolean phoneVerified, Set<String> roles,
                       boolean active) {
    }

    Optional<UserSummary> find(UUID userId);

    /** The name to show other people: first name and an initial ("Tunde B."), never the email. */
    String publicName(UUID userId);

    /** Exact email (any case); empty when there's no such user or it isn't an email. */
    Optional<UserSummary> findByEmail(String email);
}
