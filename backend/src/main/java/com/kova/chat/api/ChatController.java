package com.kova.chat.api;

import com.kova.catalog.api.Catalog;
import com.kova.catalog.api.Catalog.ListingSnapshot;
import com.kova.chat.application.ChatService;
import com.kova.chat.domain.ContactKind;
import com.kova.chat.infrastructure.ChatStore;
import com.kova.chat.infrastructure.ChatStore.Conversation;
import com.kova.chat.infrastructure.ChatStore.Message;
import com.kova.identity.api.UserDirectory;
import com.kova.reviews.domain.PersonReportReason;
import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.web.Cursor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sending and reading. New messages also arrive live over {@code /ws} (STOMP, {@code /user/queue/chat}). */
@RestController
@RequestMapping("/api/v1/conversations")
@SecurityRequirement(name = "bearer")
@Tag(name = "Chat", description = "Buyer and seller, one conversation per listing.")
class ChatController {

    record OpenConversationRequest(@Nullable @Schema(description = "Buyer: ask about this listing") UUID listingId,
                                   @Nullable @Schema(description = "Or write to the other side of this order") UUID orderId) {
    }

    record SendChatRequest(@NotNull @Schema(description = "Made by the client; sending it again returns the first message") UUID clientId,
                           @NotBlank @Size(max = 2000) String text) {
    }

    record ReportChatRequest(@NotNull PersonReportReason reason, @Nullable @Size(max = 1000) String note) {
    }

    record ChatMessageView(UUID id, boolean mine, String text, Instant sentAt,
                           @Schema(description = "Contact details or outside payment Kova noticed; show a warning") List<ContactKind> flags) {
    }

    record ConversationView(UUID id, UUID listingId, String title, @Nullable String coverUrl,
                            @Nullable @Schema(description = "Null when the listing is gone") Long priceKobo, UUID storeId,
                            @Schema(description = "Store name for the buyer, first name and initial for the seller") String withName,
                            @Schema(description = "You are the seller here") boolean selling, @Nullable String lastMessage,
                            boolean lastMine, @Nullable Instant lastMessageAt, int unread) {
    }

    record ConversationPage(List<ConversationView> items, @Nullable String nextCursor) {
    }

    record ChatMessagePage(@Schema(description = "Newest first") List<ChatMessageView> items, @Nullable String nextCursor) {
    }

    record UnreadChats(@Schema(description = "Conversations with something new") int conversations) {
    }

    private final ChatService chat;
    private final ChatStore store;
    private final Catalog catalog;
    private final UserDirectory users;

    ChatController(ChatService chat, ChatStore store, Catalog catalog, UserDirectory users) {
        this.chat = chat;
        this.store = store;
        this.catalog = catalog;
        this.users = users;
    }

    @PostMapping
    @Operation(summary = "Open the conversation about a listing or an order; the same one every time. It stays out of the lists until someone writes.")
    ConversationView open(@Valid @RequestBody OpenConversationRequest r) {
        if ((r.listingId() == null) == (r.orderId() == null)) {
            throw KovaException.badRequest("LISTING_OR_ORDER", "Send a listingId or an orderId.");
        }
        UUID me = CurrentUser.id();
        return views(List.of(r.listingId() != null ? chat.openForListing(me, r.listingId()) : chat.openForOrder(me, r.orderId())), me).getFirst();
    }

    @GetMapping
    @Operation(summary = "Your conversations, latest message first.")
    ConversationPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit) {
        int size = Math.clamp(limit, 1, 50);
        After after = After.of(cursor);
        UUID me = CurrentUser.id();
        List<Conversation> found = store.of(me, after.time(), after.id(), size + 1);
        List<Conversation> page = found.size() > size ? found.subList(0, size) : found;
        return new ConversationPage(views(page, me),
                found.size() > size ? Cursor.encode(page.getLast().lastMessageAt(), page.getLast().id()) : null);
    }

    @GetMapping("/unread-count")
    UnreadChats unread() {
        return new UnreadChats(store.unreadConversations(CurrentUser.id()));
    }

    @GetMapping("/{id}")
    ConversationView get(@PathVariable UUID id) {
        UUID me = CurrentUser.id();
        return views(List.of(chat.get(me, id)), me).getFirst();
    }

    @GetMapping("/{id}/messages")
    @Operation(summary = "Messages, newest first; the cursor goes back in time.")
    ChatMessagePage messages(@PathVariable UUID id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "30") int limit) {
        int size = Math.clamp(limit, 1, 100);
        After before = After.of(cursor);
        UUID me = CurrentUser.id();
        chat.get(me, id);
        List<Message> found = store.page(id, before.time(), before.id(), size + 1);
        List<Message> page = found.size() > size ? found.subList(0, size) : found;
        return new ChatMessagePage(page.stream().map(m -> view(m, me)).toList(),
                found.size() > size ? Cursor.encode(page.getLast().sentAt(), page.getLast().id()) : null);
    }

    @PostMapping("/{id}/messages")
    @Operation(summary = "Send a message. If flags come back, tell the sender why staying on Kova keeps them safe.")
    ChatMessageView send(@PathVariable UUID id, @Valid @RequestBody SendChatRequest r) {
        UUID me = CurrentUser.id();
        return view(chat.send(me, id, r.clientId(), r.text()), me);
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@PathVariable UUID id) {
        chat.markRead(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Report the other person. An admin can then read this conversation.")
    void report(@PathVariable UUID id, @Valid @RequestBody ReportChatRequest r) {
        chat.report(CurrentUser.id(), id, r.reason(), r.note());
    }

    private static ChatMessageView view(Message m, UUID me) {
        return new ChatMessageView(m.id(), m.senderId().equals(me), m.text(), m.sentAt(), m.flags());
    }

    private List<ConversationView> views(List<Conversation> page, UUID me) {
        Map<UUID, ListingSnapshot> listings = catalog.findAll(page.stream().map(Conversation::listingId).distinct().toList());
        return page.stream().map(c -> {
            ListingSnapshot l = listings.get(c.listingId());
            boolean selling = c.sellerId().equals(me);
            return new ConversationView(c.id(), c.listingId(), c.title(), l == null ? null : l.coverImageUrl(),
                    l == null ? null : l.price().kobo(), c.vendorId(), selling ? users.publicName(c.buyerId()) : chat.storeName(c.vendorId()),
                    selling, c.lastMessage(), me.equals(c.lastSenderId()), c.lastMessageAt(), c.unread(me));
        }).toList();
    }

    /** A decoded (time, id) cursor. */
    private record After(@Nullable Instant time, @Nullable UUID id) {

        static After of(@Nullable String cursor) {
            String[] parts = Cursor.decode(cursor, 2);
            if (parts == null) {
                return new After(null, null);
            }
            try {
                return new After(Instant.parse(parts[0]), UUID.fromString(parts[1]));
            } catch (java.time.DateTimeException | IllegalArgumentException e) {
                throw Cursor.badCursor();
            }
        }
    }
}
