package com.kova.identity.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Blocking an account after reports (SYSTEM.md §16). Who may do it is the caller's job to check. */
public interface AccountSuspensions {

    record Suspension(UUID userId, Instant since, String reason) {
    }

    /** Signs the person out everywhere and refuses new sign-ins. {@code CANNOT_SUSPEND} for admins. */
    void suspend(UUID userId, String reason);

    void reinstate(UUID userId);

    /** Latest first. */
    List<Suspension> current(int limit);
}
