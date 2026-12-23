package com.kova.chat.infrastructure;

import com.kova.chat.domain.ContactKind;
import com.kova.shared.id.UuidV7;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Conversations and their messages. Unread counts are kept on the conversation, changed in the same transaction as the message. */
@Component
public class ChatStore {

    public record Conversation(UUID id, UUID listingId, UUID vendorId, UUID buyerId, UUID sellerId, String title,
                               @Nullable Instant lastMessageAt, @Nullable String lastMessage, @Nullable UUID lastSenderId,
                               int buyerUnread, int sellerUnread) {

        public boolean has(UUID userId) {
            return buyerId.equals(userId) || sellerId.equals(userId);
        }

        public UUID other(UUID userId) {
            return buyerId.equals(userId) ? sellerId : buyerId;
        }

        public int unread(UUID userId) {
            return buyerId.equals(userId) ? buyerUnread : sellerUnread;
        }
    }

    public record Message(UUID id, UUID conversationId, UUID senderId, String text, Instant sentAt, List<ContactKind> flags) {
    }

    /** Someone to tell about unread messages. */
    public record Waiting(UUID conversationId, UUID recipientId, UUID buyerId, UUID vendorId, boolean toBuyer, String title) {
    }

    private final JdbcClient jdbc;

    ChatStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The conversation of this buyer about this listing, created if needed. */
    public Conversation open(UUID listingId, UUID vendorId, UUID buyerId, UUID sellerId, String title, Instant now) {
        jdbc.sql("""
                        INSERT INTO conversations (id, listing_id, vendor_id, buyer_id, seller_id, title, created_at)
                        VALUES (:id, :listing, :vendor, :buyer, :seller, :title, :now) ON CONFLICT (buyer_id, listing_id) DO NOTHING
                        """)
                .param("id", UuidV7.generate()).param("listing", listingId).param("vendor", vendorId).param("buyer", buyerId)
                .param("seller", sellerId).param("title", title).param("now", utc(now)).update();
        return byListing(buyerId, listingId).orElseThrow();
    }

    public Optional<Conversation> byListing(UUID buyerId, UUID listingId) {
        return jdbc.sql("SELECT * FROM conversations WHERE buyer_id = :buyer AND listing_id = :listing")
                .param("buyer", buyerId).param("listing", listingId).query(ChatStore::conversation).optional();
    }

    public Optional<Conversation> find(UUID id) {
        return jdbc.sql("SELECT * FROM conversations WHERE id = :id").param("id", id).query(ChatStore::conversation).optional();
    }

    /** Messages of one conversation are written one at a time, so their order and the unread counts are right. */
    public Optional<Conversation> lock(UUID id) {
        return jdbc.sql("SELECT * FROM conversations WHERE id = :id FOR UPDATE").param("id", id).query(ChatStore::conversation).optional();
    }

    /** Conversations with messages, latest first, after a (last_message_at, id) cursor. */
    public List<Conversation> of(UUID userId, @Nullable Instant afterTime, @Nullable UUID afterId, int limit) {
        boolean paged = afterTime != null && afterId != null;
        JdbcClient.StatementSpec q = jdbc.sql("SELECT * FROM conversations WHERE (buyer_id = :user OR seller_id = :user) AND last_message_at IS NOT NULL"
                        + (paged ? " AND (last_message_at, id) < (:time, :id)" : "") + " ORDER BY last_message_at DESC, id DESC LIMIT :limit")
                .param("user", userId).param("limit", limit);
        if (paged) {
            q = q.param("time", utc(afterTime)).param("id", afterId);
        }
        return q.query(ChatStore::conversation).list();
    }

    /** How many conversations have something new for this person. */
    public int unreadConversations(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM conversations WHERE (buyer_id = :user AND buyer_unread > 0) OR (seller_id = :user AND seller_unread > 0)")
                .param("user", userId).query(Integer.class).single();
    }

    public Optional<Message> byClientId(UUID conversationId, UUID clientId) {
        return jdbc.sql("SELECT * FROM chat_messages WHERE conversation_id = :c AND client_id = :client")
                .param("c", conversationId).param("client", clientId).query(ChatStore::message).optional();
    }

    /** Call with the conversation locked. */
    public Message add(Conversation c, UUID senderId, UUID clientId, String text, Set<ContactKind> flags, Instant now) {
        UUID id = UuidV7.generate();
        jdbc.sql("""
                        INSERT INTO chat_messages (id, conversation_id, sender_id, client_id, body, created_at, flags)
                        VALUES (:id, :c, :sender, :client, :body, :now, :flags)
                        """)
                .param("id", id).param("c", c.id()).param("sender", senderId).param("client", clientId).param("body", text)
                .param("now", utc(now)).param("flags", flags.stream().map(Enum::name).collect(Collectors.joining(","))).update();
        String to = c.buyerId().equals(senderId) ? "seller" : "buyer";
        jdbc.sql(("UPDATE conversations SET last_message_at = :now, last_message = :preview, last_sender_id = :sender, "
                        + "%1$s_unread = %1$s_unread + 1, %1$s_unread_since = coalesce(%1$s_unread_since, :now) WHERE id = :id").formatted(to))
                .param("now", utc(now)).param("preview", text.length() > 120 ? text.substring(0, 117) + "..." : text)
                .param("sender", senderId).param("id", c.id()).update();
        return new Message(id, c.id(), senderId, text, now, List.copyOf(flags));
    }

    /** Newest first, before a (created_at, id) cursor. */
    public List<Message> page(UUID conversationId, @Nullable Instant beforeTime, @Nullable UUID beforeId, int limit) {
        boolean paged = beforeTime != null && beforeId != null;
        JdbcClient.StatementSpec q = jdbc.sql("SELECT * FROM chat_messages WHERE conversation_id = :c"
                        + (paged ? " AND (created_at, id) < (:time, :id)" : "") + " ORDER BY created_at DESC, id DESC LIMIT :limit")
                .param("c", conversationId).param("limit", limit);
        if (paged) {
            q = q.param("time", utc(beforeTime)).param("id", beforeId);
        }
        return q.query(ChatStore::message).list();
    }

    /** @return false if there was nothing unread */
    public boolean markRead(Conversation c, UUID userId) {
        String side = c.buyerId().equals(userId) ? "buyer" : "seller";
        return jdbc.sql("UPDATE conversations SET %1$s_unread = 0, %1$s_unread_since = NULL, %1$s_notified_at = NULL WHERE id = :id AND %1$s_unread > 0".formatted(side))
                .param("id", c.id()).update() == 1;
    }

    /** Takes the people whose messages have been unread since before {@code before}, marking them as told. */
    public List<Waiting> takeUnread(boolean buyers, Instant before, Instant now, int limit) {
        String side = buyers ? "buyer" : "seller";
        return jdbc.sql("""
                        UPDATE conversations SET %1$s_notified_at = :now WHERE id IN (
                            SELECT id FROM conversations WHERE %1$s_unread_since <= :before AND %1$s_notified_at IS NULL
                            ORDER BY %1$s_unread_since LIMIT :limit FOR UPDATE SKIP LOCKED)
                        RETURNING id, %1$s_id AS recipient, buyer_id, vendor_id, title
                        """.formatted(side))
                .param("now", utc(now)).param("before", utc(before)).param("limit", limit)
                .query((rs, n) -> new Waiting(rs.getObject("id", UUID.class), rs.getObject("recipient", UUID.class),
                        rs.getObject("buyer_id", UUID.class), rs.getObject("vendor_id", UUID.class), buyers, rs.getString("title")))
                .list();
    }

    /** Flagged messages no admin has looked at, the longest-waiting first. */
    public List<Message> flagged(int limit) {
        return jdbc.sql("SELECT * FROM chat_messages WHERE flags <> '' AND reviewed_at IS NULL ORDER BY created_at, id LIMIT :limit")
                .param("limit", limit).query(ChatStore::message).list();
    }

    /** Marks this conversation's flags as looked at. @return who wrote them */
    public Set<UUID> review(UUID conversationId, Instant now) {
        return Set.copyOf(jdbc.sql("UPDATE chat_messages SET reviewed_at = :now WHERE conversation_id = :c AND flags <> '' AND reviewed_at IS NULL RETURNING sender_id")
                .param("now", utc(now)).param("c", conversationId).query(UUID.class).list());
    }

    private static Conversation conversation(ResultSet rs, int n) throws SQLException {
        Timestamp last = rs.getTimestamp("last_message_at");
        return new Conversation(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class), rs.getObject("vendor_id", UUID.class),
                rs.getObject("buyer_id", UUID.class), rs.getObject("seller_id", UUID.class), rs.getString("title"),
                last == null ? null : last.toInstant(), rs.getString("last_message"), rs.getObject("last_sender_id", UUID.class),
                rs.getInt("buyer_unread"), rs.getInt("seller_unread"));
    }

    private static Message message(ResultSet rs, int n) throws SQLException {
        String flags = rs.getString("flags");
        return new Message(rs.getObject("id", UUID.class), rs.getObject("conversation_id", UUID.class), rs.getObject("sender_id", UUID.class),
                rs.getString("body"), rs.getTimestamp("created_at").toInstant(),
                flags.isEmpty() ? List.of() : Arrays.stream(flags.split(",")).map(ContactKind::valueOf).toList());
    }

    private static OffsetDateTime utc(Instant t) {
        return t.atOffset(ZoneOffset.UTC);
    }
}
