package com.kova.notifications.application;

/** Delivers one SMS. Termii later; until there is a key, {@code mailpit} shows SMS in Mailpit. */
public interface SmsSender {

    void send(String phoneE164, String text);
}
