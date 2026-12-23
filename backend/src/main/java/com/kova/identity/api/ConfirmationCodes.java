package com.kova.identity.api;

import java.util.UUID;

/** Email codes that confirm a sensitive action of a signed-in user (e.g. a withdrawal). */
public interface ConfirmationCodes {

    enum Action { WITHDRAWAL, PAYOUT_CHANGE }

    /** Emails a 6-digit code to the user's address. Rate limited. */
    void send(Action action, UUID userId);

    /** @throws com.kova.shared.error.KovaException {@code INVALID_CODE} if wrong, expired or out of attempts */
    void verify(Action action, UUID userId, String code);
}
