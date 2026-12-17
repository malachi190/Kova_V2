package com.kova.shared.notify;

import java.time.Duration;

/**
 * Sends messages that must go out <b>right now</b>, during the request. One-time codes are sent
 * this way instead of through the outbox, so a code is never written to the database or RabbitMQ
 * (ADR 0004). Everything that can wait goes through events.
 * <p>
 * Lives in {@code shared} so that identity (which sends codes) does not depend on the notifications
 * module, which itself reads orders, stores and users: that would be a cycle. Implemented by
 * {@code notifications.application.NotifierService}.
 */
public interface Notifier {

    /** @param purpose shown to the user, e.g. "sign in to Kova" */
    void sendOtpEmail(String email, String code, String purpose, Duration validFor);
}
