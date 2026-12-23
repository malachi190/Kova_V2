package com.kova.chat.application;

import com.kova.chat.infrastructure.ChatStore.Message;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Tells a person's open browser tabs that something happened, once it is saved. Best effort: the database
 * is the truth, and a page that missed a push catches up when it reconnects or reloads.
 */
@Component
class ChatPush {

    static final String QUEUE = "/queue/chat";

    /** @param message null when the person read the conversation in another tab */
    record Update(UUID conversationId, @Nullable MessageUpdate message) {
    }

    record MessageUpdate(UUID id, boolean mine, String text, java.time.Instant sentAt, java.util.List<com.kova.chat.domain.ContactKind> flags) {
    }

    private final ObjectProvider<SimpMessagingTemplate> sockets; // only the API has open sockets

    ChatPush(ObjectProvider<SimpMessagingTemplate> sockets) {
        this.sockets = sockets;
    }

    void message(UUID userId, Message m) {
        send(userId, new Update(m.conversationId(), new MessageUpdate(m.id(), m.senderId().equals(userId), m.text(), m.sentAt(), m.flags())));
    }

    void read(UUID userId, UUID conversationId) {
        send(userId, new Update(conversationId, null));
    }

    private void send(UUID userId, Update update) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sockets.ifAvailable(s -> s.convertAndSendToUser(userId.toString(), QUEUE, update));
            }
        });
    }
}
