package com.kova.chat.application;

import com.kova.catalog.api.Catalog;
import com.kova.catalog.api.Catalog.ListingSnapshot;
import com.kova.chat.api.ChatEvents;
import com.kova.chat.domain.ContactDetector;
import com.kova.chat.infrastructure.ChatStore;
import com.kova.chat.infrastructure.ChatStore.Conversation;
import com.kova.chat.infrastructure.ChatStore.Message;
import com.kova.chat.infrastructure.ChatStore.Waiting;
import com.kova.identity.api.UserDirectory;
import com.kova.orders.api.Orders;
import com.kova.orders.api.Orders.OrderSummary;
import com.kova.reviews.api.PeopleReports;
import com.kova.reviews.domain.PersonReportReason;
import com.kova.reviews.domain.ReportContext;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Conversations between a buyer and a seller about a listing (SYSTEM.md §17). */
@Service
public class ChatService {

    /** Unread for this long: tell them by bell and email. */
    static final Duration TELL_AFTER = Duration.ofMinutes(3);
    private static final int BATCH = 100;

    private final ChatStore store;
    private final ChatPush push;
    private final Catalog catalog;
    private final Orders orders;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final PeopleReports reports;
    private final RateLimiter limiter;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final Clock clock;

    ChatService(ChatStore store, ChatPush push, Catalog catalog, Orders orders, VendorDirectory vendors, UserDirectory users,
                PeopleReports reports, RateLimiter limiter, Outbox outbox, AuditTrail audit, Clock clock) {
        this.store = store;
        this.push = push;
        this.catalog = catalog;
        this.orders = orders;
        this.vendors = vendors;
        this.users = users;
        this.reports = reports;
        this.limiter = limiter;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** A buyer asks about a listing. */
    @Transactional
    public Conversation openForListing(UUID userId, UUID listingId) {
        Optional<Conversation> existing = store.byListing(userId, listingId);
        if (existing.isPresent()) {
            return existing.get();
        }
        ListingSnapshot listing = catalog.find(listingId)
                .orElseThrow(() -> KovaException.notFound("LISTING_NOT_FOUND", "That listing does not exist."));
        VendorSummary seller = vendors.find(listing.vendorId()).filter(VendorSummary::canSell)
                .orElseThrow(() -> KovaException.unprocessable("SELLER_UNAVAILABLE", "This seller can't receive messages right now."));
        if (seller.userId().equals(userId)) {
            throw KovaException.unprocessable("OWN_LISTING", "This is your own listing.");
        }
        limiter.check("chat-open", userId.toString());
        return store.open(listingId, seller.id(), userId, seller.userId(), listing.title(), clock.instant());
    }

    /** Either side of an order writes to the other. */
    @Transactional
    public Conversation openForOrder(UUID userId, UUID orderId) {
        OrderSummary o = orders.find(orderId).orElseThrow(ChatService::orderNotFound);
        VendorSummary seller = vendors.find(o.vendorId()).orElseThrow(ChatService::orderNotFound);
        if (!userId.equals(o.buyerId()) && !userId.equals(seller.userId())) {
            throw orderNotFound();
        }
        return store.open(o.listingId(), seller.id(), o.buyerId(), seller.userId(), o.title(), clock.instant());
    }

    @Transactional(readOnly = true)
    public Conversation get(UUID userId, UUID conversationId) {
        return store.find(conversationId).filter(c -> c.has(userId)).orElseThrow(ChatService::notFound);
    }

    /** Sends a message. Contact details are never blocked: the sender is warned and an admin sees it. */
    @Transactional
    public Message send(UUID userId, UUID conversationId, UUID clientId, String text) {
        limiter.check("chat-send", userId.toString());
        Conversation c = store.lock(conversationId).filter(x -> x.has(userId)).orElseThrow(ChatService::notFound);
        Optional<Message> sent = store.byClientId(conversationId, clientId);
        if (sent.isPresent()) {
            return sent.get();
        }
        if (!active(userId)) {
            throw KovaException.forbidden("ACCOUNT_DISABLED", "This account is suspended.");
        }
        UUID other = c.other(userId);
        if (!active(other)) {
            throw KovaException.unprocessable("RECIPIENT_UNAVAILABLE", "This person can't receive messages right now.");
        }
        String body = text.strip();
        // Postgres keeps microseconds; what we push must equal what a reload reads.
        Message m = store.add(c, userId, clientId, body, ContactDetector.find(body), clock.instant().truncatedTo(ChronoUnit.MICROS));
        push.message(userId, m);
        push.message(other, m);
        return m;
    }

    @Transactional
    public void markRead(UUID userId, UUID conversationId) {
        if (store.markRead(get(userId, conversationId), userId)) {
            push.read(userId, conversationId);
        }
    }

    @Transactional
    public void report(UUID userId, UUID conversationId, PersonReportReason reason, @Nullable String note) {
        reports.report(userId, get(userId, conversationId).other(userId), ReportContext.CHAT, conversationId, reason, note);
    }

    /** Worker: one bell and email per batch of unread messages, not one per message. */
    @Transactional
    public int tellUnread() {
        Instant now = clock.instant();
        int told = 0;
        for (boolean buyers : new boolean[] {true, false}) {
            for (Waiting w : store.takeUnread(buyers, now.minus(TELL_AFTER), now, BATCH)) {
                String from = w.toBuyer() ? storeName(w.vendorId()) : users.publicName(w.buyerId());
                outbox.publish(ChatEvents.UNREAD, Map.of("conversationId", w.conversationId(), "recipientId", w.recipientId(),
                        "senderName", from, "title", w.title()));
                told++;
            }
        }
        return told;
    }

    // ---- admin ------------------------------------------------------------------------------------

    /** Private messages: opening them is written to the audit log. */
    @Transactional
    public Conversation openAsAdmin(UUID conversationId) {
        Conversation c = store.find(conversationId).orElseThrow(ChatService::notFound);
        audit.record("chat.read-by-admin", "conversation", conversationId, null, null);
        return c;
    }

    /** Clears the flags. {@code report}: also puts whoever wrote them in the People queue. */
    @Transactional
    public void review(UUID adminId, UUID conversationId, boolean report) {
        Conversation c = store.find(conversationId).orElseThrow(ChatService::notFound);
        Set<UUID> writers = store.review(conversationId, clock.instant());
        if (writers.isEmpty()) {
            throw KovaException.conflict("ALREADY_REVIEWED", "Someone already reviewed this chat.");
        }
        if (report) {
            writers.forEach(w -> reports.report(adminId, w, ReportContext.CHAT, conversationId, PersonReportReason.OFF_KOVA_PAYMENT,
                    "Flagged by the chat check about \"" + c.title() + "\"."));
        }
        audit.record("chat.flags-reviewed", "conversation", conversationId, null, Map.of("reported", report));
    }

    public String storeName(UUID vendorId) {
        return vendors.find(vendorId).map(VendorSummary::storeName).orElse("The seller");
    }

    private boolean active(UUID userId) {
        return users.find(userId).map(UserDirectory.UserSummary::active).orElse(false);
    }

    private static KovaException notFound() {
        return KovaException.notFound("CONVERSATION_NOT_FOUND", "That conversation does not exist.");
    }

    private static KovaException orderNotFound() {
        return KovaException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
    }
}
