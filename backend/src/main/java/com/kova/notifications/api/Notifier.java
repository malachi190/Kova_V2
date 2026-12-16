package com.kova.notifications.api;

import java.time.Duration;

/**
 * Sends messages that must go out <b>right now</b>, during the request. One-time codes are sent
 * this way instead of through the outbox, so a code is never written to the database or RabbitMQ
 * (ADR 0004). Everything that can wait goes through events.
 */
public interface Notifier {

    /** @param purpose shown to the user, e.g. "sign in to Kova" */
    void sendOtpEmail(String email, String code, String purpose, Duration validFor);

    void sendOtpSms(String phoneE164, String code, Duration validFor);
}
