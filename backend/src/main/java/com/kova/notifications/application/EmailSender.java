package com.kova.notifications.application;

/** Delivers one email. SMTP today (Mailpit locally); Resend or Brevo later (SYSTEM.md §14). */
public interface EmailSender {

    void send(String to, String subject, String html);
}
