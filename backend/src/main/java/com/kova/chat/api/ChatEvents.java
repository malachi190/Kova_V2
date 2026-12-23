package com.kova.chat.api;

/** Payload: {@code conversationId}, {@code recipientId}, {@code senderName}, {@code title}. */
public final class ChatEvents {

    /** Someone hasn't read a message for a few minutes. Once per batch of unread messages. */
    public static final String UNREAD = "chat.unread";

    private ChatEvents() {
    }
}
