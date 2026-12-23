package com.kova.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.chat.application.ChatService;
import com.kova.shared.security.SecurityProperties;
import com.kova.support.Api.Response;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Conversations, live updates, unread notices and the review of flagged messages (SYSTEM.md §17). */
class ChatIT extends IntegrationTest {

    @Autowired
    ChatService chat;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    SecurityProperties security;

    private final List<StompSession> sessions = new ArrayList<>();

    @AfterEach
    void closeSockets() {
        sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
    }

    Response open(String listing, String token) {
        return api.post("/api/v1/conversations", Map.of("listingId", listing), token);
    }

    Response send(String chatId, String token, String text) {
        return api.post("/api/v1/conversations/" + chatId + "/messages", Map.of("clientId", UUID.randomUUID(), "text", text), token);
    }

    JsonNode chats(String token) {
        return api.get("/api/v1/conversations", token).body().get("items");
    }

    int unread(String token) {
        return api.get("/api/v1/conversations/unread-count", token).body().get("conversations").asInt();
    }

    StompSession connect(String token, String origin) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        WebSocketHttpHeaders http = new WebSocketHttpHeaders();
        http.setOrigin(origin);
        StompHeaders stomp = new StompHeaders();
        if (token != null) {
            stomp.add("Authorization", "Bearer " + token);
        }
        StompSession session = client.connectAsync("ws://localhost:" + port + "/ws", http, stomp, new StompSessionHandlerAdapter() {
        }).get(5, TimeUnit.SECONDS);
        sessions.add(session);
        return session;
    }

    BlockingQueue<JsonNode> listen(StompSession session, String destination) {
        BlockingQueue<JsonNode> got = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                got.add(json.readTree(new String((byte[]) payload, StandardCharsets.UTF_8)));
            }
        });
        return got;
    }

    @Test
    void aBuyerAsksAndTheSellerAnswers() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String listing = liveListing(seller, 5_000, 1);
        assertThat(open(listing, null).status()).isEqualTo(401);
        assertThat(open(listing, seller.token()).code()).isEqualTo("OWN_LISTING");
        assertThat(open(UUID.randomUUID().toString(), buyer.token()).code()).isEqualTo("LISTING_NOT_FOUND");
        String id = open(listing, buyer.token()).text("id");
        assertThat(open(listing, buyer.token()).text("id")).isEqualTo(id);
        assertThat(chats(seller.token()).size()).as("nothing written yet").isZero();

        Response sent = send(id, buyer.token(), "  Is it still available?  ");
        assertThat(sent.text("text")).isEqualTo("Is it still available?");
        assertThat(sent.body().get("flags").size()).isZero();
        assertThat(unread(seller.token())).isEqualTo(1);
        assertThat(unread(buyer.token())).isZero();
        JsonNode inbox = chats(seller.token()).get(0);
        assertThat(inbox.get("unread").asInt()).isEqualTo(1);
        assertThat(inbox.get("selling").asBoolean()).isTrue();
        assertThat(inbox.get("priceKobo").asLong()).isEqualTo(500_000);
        assertThat(inbox.toString()).doesNotContain(buyer.email());

        api.post("/api/v1/conversations/" + id + "/read", null, seller.token());
        assertThat(unread(seller.token())).isZero();
        send(id, seller.token(), "Yes it is");
        JsonNode messages = api.get("/api/v1/conversations/" + id + "/messages", buyer.token()).body().get("items");
        assertThat(messages.valueStream().map(m -> m.get("text").asString())).containsExactly("Yes it is", "Is it still available?");
        assertThat(messages.get(1).get("mine").asBoolean()).isTrue();

        // Nobody else gets in.
        String stranger = buyer().token();
        assertThat(api.get("/api/v1/conversations/" + id, stranger).code()).isEqualTo("CONVERSATION_NOT_FOUND");
        assertThat(api.get("/api/v1/conversations/" + id + "/messages", stranger).status()).isEqualTo(404);
        assertThat(send(id, stranger, "Hi").status()).isEqualTo(404);
        assertThat(api.post("/api/v1/conversations/" + id + "/read", null, stranger).status()).isEqualTo(404);
        assertThat(send(id, buyer.token(), "   ").status()).isEqualTo(400);
        assertThat(send(id, buyer.token(), "x".repeat(2001)).status()).isEqualTo(400);
    }

    @Test
    void aRetriedMessageIsPostedOnce() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = open(liveListing(seller, 5_000, 1), buyer.token()).text("id");
        Map<String, Object> body = Map.of("clientId", UUID.randomUUID(), "text", "Hello");
        List<CompletableFuture<Response>> both = List.of(
                CompletableFuture.supplyAsync(() -> api.post("/api/v1/conversations/" + id + "/messages", body, buyer.token())),
                CompletableFuture.supplyAsync(() -> api.post("/api/v1/conversations/" + id + "/messages", body, buyer.token())));
        assertThat(both.get(0).join().text("id")).isEqualTo(both.get(1).join().text("id"));
        assertThat(chats(seller.token()).get(0).get("unread").asInt()).isEqualTo(1);
    }

    @Test
    void longConversationsComeInPages() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = open(liveListing(seller, 5_000, 1), buyer.token()).text("id");
        for (int i = 1; i <= 5; i++) {
            send(id, buyer.token(), "m" + i);
        }
        String path = "/api/v1/conversations/" + id + "/messages?limit=3";
        JsonNode first = api.get(path, buyer.token()).body();
        assertThat(first.get("items").valueStream().map(m -> m.get("text").asString())).containsExactly("m5", "m4", "m3");
        JsonNode second = api.get(path + "&cursor=" + first.get("nextCursor").asString(), buyer.token()).body();
        assertThat(second.get("items").valueStream().map(m -> m.get("text").asString())).containsExactly("m2", "m1");
        assertThat(second.get("nextCursor").isNull()).isTrue();
        assertThat(api.get(path + "&cursor=eHx5", buyer.token()).code()).isEqualTo("BAD_CURSOR");
    }

    @Test
    void messagesArriveLiveOnlyForTheTwoPeopleInTheChat() throws Exception {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = open(liveListing(seller, 5_000, 1), buyer.token()).text("id");
        BlockingQueue<JsonNode> sellerGets = listen(connect(seller.token(), security.frontendOrigin()), "/user/queue/chat");
        BlockingQueue<JsonNode> strangerGets = listen(connect(buyer().token(), security.frontendOrigin()), "/user/queue/chat");
        Thread.sleep(300); // the simple broker doesn't confirm subscriptions

        send(id, buyer.token(), "Hello there");
        JsonNode got = sellerGets.poll(5, TimeUnit.SECONDS);
        assertThat(got).isNotNull();
        assertThat(got.get("conversationId").asString()).isEqualTo(id);
        assertThat(got.get("message").get("text").asString()).isEqualTo("Hello there");
        assertThat(got.get("message").get("mine").asBoolean()).isFalse();
        // Read in one tab: the others hear about it.
        api.post("/api/v1/conversations/" + id + "/read", null, seller.token());
        assertThat(sellerGets.poll(5, TimeUnit.SECONDS).get("message").isNull()).isTrue();
        assertThat(strangerGets).isEmpty();
    }

    @Test
    void theSocketNeedsATokenTheRightOriginAndTheRightQueue() throws Exception {
        assertThatThrownBy(() -> connect(null, security.frontendOrigin())).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> connect("not.a.token", security.frontendOrigin())).isInstanceOf(Exception.class);
        Buyer buyer = buyer();
        assertThatThrownBy(() -> connect(buyer.token(), "https://evil.example")).isInstanceOf(Exception.class);
        StompSession nosy = connect(buyer.token(), security.frontendOrigin());
        listen(nosy, "/queue/chat");
        await().atMost(Duration.ofSeconds(5)).until(() -> !nosy.isConnected());
        StompSession writer = connect(buyer.token(), security.frontendOrigin());
        writer.send("/user/" + UUID.randomUUID() + "/queue/chat", "{}".getBytes(StandardCharsets.UTF_8));
        await().atMost(Duration.ofSeconds(5)).until(() -> !writer.isConnected());
    }

    @Test
    void unreadMessagesAreMentionedOnceUntilRead() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = open(liveListing(seller, 5_000, 1), buyer.token()).text("id");
        send(id, buyer.token(), "Hello");
        chat.tellUnread();
        assertThat(told(id)).as("too soon").isZero();
        jdbc.sql("UPDATE conversations SET seller_unread_since = now() - interval '4 minutes' WHERE id = :id").param("id", UUID.fromString(id)).update();
        chat.tellUnread();
        send(id, buyer.token(), "Are you there?");
        chat.tellUnread();
        assertThat(told(id)).isEqualTo(1);
        assertThat(mailpit.latestText(seller.email(), "New message from")).contains("Vintage bomber jacket").doesNotContain("Hello");
        api.post("/api/v1/conversations/" + id + "/read", null, seller.token());
        send(id, buyer.token(), "One more thing");
        jdbc.sql("UPDATE conversations SET seller_unread_since = now() - interval '4 minutes' WHERE id = :id").param("id", UUID.fromString(id)).update();
        chat.tellUnread();
        assertThat(told(id)).isEqualTo(2);
    }

    private long told(String chatId) {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE type = 'chat.unread' AND payload->>'conversationId' = :id")
                .param("id", chatId).query(Long.class).single();
    }

    @Test
    void contactDetailsAreDeliveredFlaggedAndReviewed() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = open(liveListing(seller, 5_000, 1), buyer.token()).text("id");
        send(id, buyer.token(), "Hi, is it new?");
        Response flagged = send(id, seller.token(), "Yes. WhatsApp me on 08031234567");
        assertThat(flagged.body().get("flags").valueStream().map(JsonNode::asString)).containsExactlyInAnyOrder("PHONE", "OTHER_APP");
        assertThat(api.get("/api/v1/conversations/" + id + "/messages", buyer.token()).body().get("items").get(0).get("flags").size()).isEqualTo(2);

        String admin = adminToken();
        assertThat(api.get("/api/v1/admin/chats/flagged", seller.token()).status()).isEqualTo(403);
        JsonNode mine = waiting(admin, id);
        assertThat(mine.get("messages").size()).as("only the flagged message").isEqualTo(1);
        assertThat(mine.get("messages").get(0).get("fromSeller").asBoolean()).isTrue();
        assertThat(api.get("/api/v1/admin/chats/" + id, admin).body().get("messages").size()).isEqualTo(2);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(jdbc.sql(
                "SELECT count(*) FROM audit_log WHERE action = 'chat.read-by-admin' AND target_id = :id").param("id", id).query(Long.class).single()).isEqualTo(1));

        assertThat(api.post("/api/v1/admin/chats/" + id + "/review", Map.of("report", true), admin).status()).isEqualTo(204);
        assertThat(waiting(admin, id)).isNull();
        assertThat(api.post("/api/v1/admin/chats/" + id + "/review", Map.of("report", true), admin).code()).isEqualTo("ALREADY_REVIEWED");
        JsonNode person = api.get("/api/v1/admin/people", admin).body().valueStream()
                .filter(p -> p.get("email").asString().equals(seller.email())).findFirst().orElseThrow();
        assertThat(person.get("reports").get(0).get("context").asString()).isEqualTo("CHAT");
    }

    private JsonNode waiting(String admin, String chatId) {
        return api.get("/api/v1/admin/chats/flagged", admin).body().valueStream().filter(c -> c.get("id").asString().equals(chatId)).findFirst().orElse(null);
    }

    @Test
    void ordersReportsAndSuspensions() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 5_000);
        String id = api.post("/api/v1/conversations", Map.of("orderId", order), seller.token()).text("id");
        assertThat(api.post("/api/v1/conversations", Map.of("orderId", order), buyer.token()).text("id")).isEqualTo(id);
        assertThat(api.post("/api/v1/conversations", Map.of("orderId", order), buyer().token()).code()).isEqualTo("ORDER_NOT_FOUND");
        assertThat(api.post("/api/v1/conversations", Map.of(), buyer.token()).code()).isEqualTo("LISTING_OR_ORDER");
        send(id, seller.token(), "Shipping today");

        assertThat(api.post("/api/v1/conversations/" + id + "/report", Map.of("reason", "ABUSE"), buyer.token()).status()).isEqualTo(204);
        String admin = adminToken();
        String user = api.get("/api/v1/me", seller.token()).text("id");
        assertThat(api.get("/api/v1/admin/people", admin).body().valueStream().map(p -> p.get("userId").asString())).contains(user);

        api.post("/api/v1/admin/people/" + user + "/suspend", Map.of("reason", "Rude to buyers"), admin);
        assertThat(send(id, buyer.token(), "Hello?").code()).isEqualTo("RECIPIENT_UNAVAILABLE");
        assertThat(send(id, seller.token(), "I'm back").code()).isEqualTo("ACCOUNT_DISABLED");
    }
}
