package com.kova.chat.api;

import com.kova.chat.application.ChatService;
import com.kova.chat.domain.ContactKind;
import com.kova.chat.infrastructure.ChatStore;
import com.kova.chat.infrastructure.ChatStore.Conversation;
import com.kova.chat.infrastructure.ChatStore.Message;
import com.kova.identity.api.UserDirectory;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/chats")
@SecurityRequirement(name = "bearer")
@Tag(name = "Chat review", description = "Admin: messages with contact details or outside payment.")
class AdminChatController {

    record AdminChatMessage(UUID id, boolean fromSeller, String text, Instant sentAt, List<ContactKind> flags) {
    }

    record AdminChat(UUID id, String title, UUID listingId, UUID storeId, String storeName, String buyerName,
                     @Schema(description = "Oldest first") List<AdminChatMessage> messages) {
    }

    record ReviewChatRequest(@Schema(description = "Also put whoever wrote the flagged messages in the People queue") boolean report) {
    }

    private final ChatService chat;
    private final ChatStore store;
    private final UserDirectory users;

    AdminChatController(ChatService chat, ChatStore store, UserDirectory users) {
        this.chat = chat;
        this.store = store;
        this.users = users;
    }

    @GetMapping("/flagged")
    @Operation(summary = "Conversations with flagged messages nobody has looked at, longest-waiting first. Only the flagged messages are included.")
    List<AdminChat> flagged() {
        Map<UUID, List<Message>> byChat = store.flagged(200).stream()
                .collect(Collectors.groupingBy(Message::conversationId, LinkedHashMap::new, Collectors.toList()));
        return byChat.entrySet().stream().map(e -> view(store.find(e.getKey()).orElseThrow(), e.getValue())).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "The last 200 messages of a conversation. Opening it is written to the audit log.")
    AdminChat get(@PathVariable UUID id) {
        return view(chat.openAsAdmin(id), store.page(id, null, null, 200).reversed());
    }

    @PostMapping("/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Clear the flags of this conversation, with or without reporting the writers.")
    void review(@PathVariable UUID id, @Valid @RequestBody ReviewChatRequest r) {
        chat.review(CurrentUser.id(), id, r.report());
    }

    private AdminChat view(Conversation c, List<Message> messages) {
        return new AdminChat(c.id(), c.title(), c.listingId(), c.vendorId(), chat.storeName(c.vendorId()), users.publicName(c.buyerId()),
                messages.stream().map(m -> new AdminChatMessage(m.id(), m.senderId().equals(c.sellerId()), m.text(), m.sentAt(), m.flags())).toList());
    }
}
