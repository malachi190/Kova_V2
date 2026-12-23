package com.kova.reviews;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.reviews.application.TrustService;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** Reviews, trust record and reports about people (SYSTEM.md §16). */
class TrustIT extends IntegrationTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TrustService trust;

    record Sale(Seller seller, Buyer buyer, String order) {
    }

    Sale completed(Seller seller) {
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 5_000);
        api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token());
        api.post("/api/v1/orders/" + order + "/confirm", null, buyer.token());
        return new Sale(seller, buyer, order);
    }

    Response review(String order, String token, int rating, String comment) {
        return api.put("/api/v1/orders/" + order + "/review", Map.of("rating", rating, "comment", comment), token);
    }

    JsonNode trustOf(Seller s) {
        return api.get("/api/v1/stores/" + s.vendorId() + "/trust", null).body();
    }

    String userId(String token) {
        return api.get("/api/v1/me", token).text("id");
    }

    List<String> bell(String token) {
        return api.get("/api/v1/notifications", token).body().get("items").valueStream().map(n -> n.get("title").asString()).toList();
    }

    @Test
    void onlyTheBuyerOfACompletedOrderCanReviewItOnce() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 5_000);
        assertThat(api.get("/api/v1/orders/" + order + "/review", buyer.token()).body().get("canWrite").asBoolean()).isFalse();
        assertThat(review(order, buyer.token(), 5, "Great").code()).isEqualTo("ORDER_NOT_COMPLETE");
        api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token());
        api.post("/api/v1/orders/" + order + "/confirm", null, buyer.token());

        assertThat(review(order, buyer().token(), 5, "Not mine").code()).isEqualTo("ORDER_NOT_FOUND");
        assertThat(review(order, seller.token(), 5, "Me!").code()).isEqualTo("ORDER_NOT_FOUND");
        assertThat(review(order, buyer.token(), 6, "x").status()).isEqualTo(400);
        assertThat(review(order, buyer.token(), 0, "x").status()).isEqualTo(400);

        api.patch("/api/v1/me", Map.of("displayName", "Tunde Ola Bakare"), buyer.token());
        Response posted = review(order, buyer.token(), 3, "  Fine.  ");
        assertThat(posted.status()).isEqualTo(200);
        assertThat(posted.text("reviewerName")).isEqualTo("Tunde B.");
        assertThat(posted.text("comment")).isEqualTo("Fine.");
        // Again = a change, not a second review.
        assertThat(review(order, buyer.token(), 5, "Better than I first thought").text("id")).isEqualTo(posted.text("id"));
        JsonNode page = api.get("/api/v1/stores/" + seller.vendorId() + "/reviews", null).body();
        assertThat(page.get("items").size()).isEqualTo(1);
        assertThat(page.get("items").get(0).get("rating").asInt()).isEqualTo(5);
        assertThat(page.toString()).doesNotContain(buyer.email());
        assertThat(trustOf(seller).get("rating").asDouble()).isEqualTo(5.0);

        // After 14 days it's final.
        jdbc.sql("UPDATE reviews SET created_at = created_at - interval '15 days' WHERE order_id = :o").param("o", UUID.fromString(order)).update();
        assertThat(review(order, buyer.token(), 1, "Changed my mind").code()).isEqualTo("REVIEW_LOCKED");
        assertThat(api.get("/api/v1/orders/" + order + "/review", buyer.token()).body().get("canWrite").asBoolean()).isFalse();
    }

    @Test
    void theSellerRepliesOnceAndBothSidesAreTold() {
        Sale s = completed(seller());
        String id = review(s.order(), s.buyer().token(), 4, "Good").text("id");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(bell(s.seller().token())).contains("New review: 4 stars"));
        String path = "/api/v1/vendor/reviews/" + id + "/reply";
        assertThat(api.post(path, Map.of("text", "Hi"), seller().token()).code()).isEqualTo("REVIEW_NOT_FOUND");
        assertThat(api.post(path, Map.of("text", "Thank you!"), s.seller().token()).text("reply")).isEqualTo("Thank you!");
        assertThat(api.post(path, Map.of("text", "Again"), s.seller().token()).code()).isEqualTo("ALREADY_REPLIED");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(bell(s.buyer().token())).anyMatch(t -> t.endsWith("replied to your review")));
    }

    @Test
    void reviewsComeInPages() {
        Seller seller = seller();
        for (int i = 1; i <= 3; i++) {
            Sale s = completed(seller);
            review(s.order(), s.buyer().token(), i, "Review " + i);
        }
        JsonNode first = api.get("/api/v1/stores/" + seller.vendorId() + "/reviews?limit=2", null).body();
        assertThat(first.get("items").valueStream().map(r -> r.get("comment").asString())).containsExactly("Review 3", "Review 2");
        JsonNode second = api.get("/api/v1/stores/" + seller.vendorId() + "/reviews?limit=2&cursor=" + first.get("nextCursor").asString(), null).body();
        assertThat(second.get("items").valueStream().map(r -> r.get("comment").asString())).containsExactly("Review 1");
        assertThat(second.get("nextCursor").isNull()).isTrue();
        assertThat(api.get("/api/v1/stores/" + seller.vendorId() + "/reviews?cursor=eHx5", null).code()).isEqualTo("BAD_CURSOR");
        assertThat(trustOf(seller).get("stars").valueStream().map(JsonNode::asInt)).containsExactly(1, 1, 1, 0, 0);
    }

    @Test
    void theWorkerKeepsTheRecordAndAwardsTheBadge() {
        Seller seller = seller();
        Sale s = completed(seller);
        review(s.order(), s.buyer().token(), 5, "Perfect");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            JsonNode mine = api.get("/api/v1/vendor/trust", seller.token()).body();
            assertThat(mine.get("completed").asInt()).isEqualTo(1);
            assertThat(mine.get("reviews").asInt()).isEqualTo(1);
            assertThat(mine.get("score").isNull()).isTrue();
        });
        // Ten more just like it (copied in SQL; placing them for real would take a minute).
        UUID vendor = UUID.fromString(seller.vendorId());
        for (int i = 0; i < 10; i++) {
            UUID copy = UUID.randomUUID();
            jdbc.sql("""
                            INSERT INTO orders SELECT (jsonb_populate_record(o, jsonb_build_object('id', :id::text, 'checkout_id', :id::text,
                                'ref', 'KV-' || substr(:id::text, 1, 6), 'rider_token_hash', null))).* FROM orders o WHERE o.id = :order
                            """).param("id", copy.toString()).param("order", UUID.fromString(s.order())).update();
            jdbc.sql("""
                            INSERT INTO reviews (id, order_id, buyer_id, vendor_id, item_title, reviewer_name, rating, created_at, updated_at)
                            SELECT gen_random_uuid(), :copy, buyer_id, vendor_id, item_title, reviewer_name, 5, now(), now() FROM reviews WHERE order_id = :order
                            """).param("copy", copy).param("order", UUID.fromString(s.order())).update();
        }
        trust.refresh(vendor);
        assertThat(trustOf(seller).get("trusted").asBoolean()).isTrue();
        assertThat(trustOf(seller).get("onTimePercent").asInt()).isEqualTo(100);
        assertThat(api.get("/api/v1/vendor/trust", seller.token()).body().get("score").asInt()).isGreaterThan(90);
        trust.refresh(vendor); // told only once
        assertThat(mailpit.latest(seller.email(), "Trusted seller")).isNotNull();
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE type = 'trust.badge-earned' AND payload->>'vendorId' = :v")
                .param("v", seller.vendorId()).query(Long.class).single()).isEqualTo(1);
        jdbc.sql("UPDATE orders SET paid_at = now() - interval '400 days' WHERE vendor_id = :v").param("v", vendor).update();
        trust.refresh(vendor);
        assertThat(trustOf(seller).get("trusted").asBoolean()).isFalse();
    }

    @Test
    void aSellerWhoCancelsLosesOnTimePoints() {
        Seller seller = seller();
        String order = paidOrder(seller, buyer(), 5_000);
        api.post("/api/v1/vendor/orders/" + order + "/cancel", Map.of("reason", "Sold it elsewhere"), seller.token());
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(api.get("/api/v1/vendor/trust", seller.token()).body().get("onTimePercent").asInt()).isZero());
        // A buyer changing their mind isn't the seller's fault.
        Seller other = seller();
        Buyer buyer = buyer();
        String second = paidOrder(other, buyer, 5_000);
        api.post("/api/v1/orders/" + second + "/cancel", null, buyer.token());
        trust.refresh(UUID.fromString(other.vendorId()));
        assertThat(api.get("/api/v1/vendor/trust", other.token()).body().get("onTimePercent").asInt()).isEqualTo(100);
    }

    @Test
    void anAdminHidesAReportedReview() {
        Sale s = completed(seller());
        String id = review(s.order(), s.buyer().token(), 1, "Rude words").text("id");
        assertThat(api.post("/api/v1/reports", Map.of("context", "REVIEW", "contextId", id, "reason", "ABUSE"), s.seller().token()).status()).isEqualTo(204);
        String admin = adminToken();
        JsonNode person = reported(admin, userId(s.buyer().token()));
        assertThat(person.get("reports").get(0).get("reviewText").asString()).isEqualTo("1★ Rude words");
        assertThat(api.post("/api/v1/admin/reviews/" + id + "/hide", Map.of("reason", "Insults"), s.seller().token()).status()).isEqualTo(403);
        assertThat(api.post("/api/v1/admin/reviews/" + id + "/hide", Map.of("reason", "Insults"), admin).status()).isEqualTo(200);
        assertThat(trustOf(s.seller()).get("reviews").asInt()).isZero();
        assertThat(api.get("/api/v1/stores/" + s.seller().vendorId() + "/reviews", null).body().get("items").size()).isZero();
        assertThat(review(s.order(), s.buyer().token(), 1, "Again").code()).isEqualTo("REVIEW_LOCKED");
        assertThat(api.post("/api/v1/admin/reviews/" + id + "/show", null, admin).status()).isEqualTo(200);
        assertThat(trustOf(s.seller()).get("reviews").asInt()).isEqualTo(1);
    }

    @Test
    void reportsAboutPeopleReachTheRightPerson() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 5_000);
        Map<String, Object> aboutOrder = Map.of("context", "ORDER", "contextId", order, "reason", "ABUSE", "note", "Insulted me");
        assertThat(api.post("/api/v1/reports", aboutOrder, buyer().token()).code()).isEqualTo("NOTHING_TO_REPORT");
        assertThat(api.post("/api/v1/reports", aboutOrder, seller.token()).status()).isEqualTo(204);
        assertThat(api.post("/api/v1/reports", aboutOrder, seller.token()).status()).isEqualTo(204); // no duplicate
        Map<String, Object> aboutStore = Map.of("context", "STORE", "contextId", seller.vendorId(), "reason", "OFF_KOVA_PAYMENT");
        assertThat(api.post("/api/v1/reports", aboutStore, buyer.token()).status()).isEqualTo(204);
        assertThat(api.post("/api/v1/reports", aboutStore, seller.token()).code()).isEqualTo("OWN_ACCOUNT");
        assertThat(api.post("/api/v1/reports", aboutStore, null).status()).isEqualTo(401);

        String admin = adminToken();
        assertThat(reported(admin, userId(buyer.token())).get("reports").size()).isEqualTo(1);
        assertThat(reported(admin, userId(seller.token())).get("reports").get(0).get("reason").asString()).isEqualTo("OFF_KOVA_PAYMENT");
        api.post("/api/v1/admin/people/" + userId(buyer.token()) + "/close-reports", Map.of("upheld", false), admin);
        assertThat(reported(admin, userId(buyer.token()))).isNull();
        assertThat(api.get("/api/v1/admin/people", seller.token()).status()).isEqualTo(403);
    }

    @Test
    void aSuspendedSellerIsSignedOutAndOffSaleUntilReinstated() {
        Seller seller = seller();
        String listing = liveListing(seller, 5_000, 2);
        String admin = adminToken();
        String user = userId(seller.token());
        String path = "/api/v1/admin/people/" + user;
        assertThat(api.post("/api/v1/admin/people/" + userId(admin) + "/suspend", Map.of("reason", "Testing"), admin).code()).isEqualTo("CANNOT_SUSPEND");
        assertThat(api.post(path + "/suspend", Map.of("reason", "Selling fakes"), admin).status()).isEqualTo(204);
        assertThat(api.post(path + "/suspend", Map.of("reason", "Selling fakes"), admin).code()).isEqualTo("ALREADY_SUSPENDED");

        assertThat(api.post("/api/v1/auth/login", Map.of("email", seller.email(), "password", "correct horse battery")).code()).isEqualTo("ACCOUNT_DISABLED");
        assertThat(api.get("/api/v1/stores/" + seller.vendorId(), null).status()).isEqualTo(404);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(api.get("/api/v1/listings/" + listing, null).text("status")).isEqualTo("PAUSED"));
        // The access token they still hold for a few minutes can't put it back on sale.
        assertThat(api.post("/api/v1/vendor/listings/" + listing + "/publish", null, seller.token()).status()).isBetween(400, 499);
        assertThat(mailpit.latestText(seller.email(), "was suspended")).contains("Selling fakes");
        assertThat(api.get("/api/v1/admin/people?queue=SUSPENDED", admin).body().valueStream()
                .filter(p -> p.get("userId").asString().equals(user)).findFirst().orElseThrow().get("suspendedReason").asString()).isEqualTo("Selling fakes");

        assertThat(api.post(path + "/reinstate", null, admin).status()).isEqualTo(204);
        String token = api.post("/api/v1/auth/login", Map.of("email", seller.email(), "password", "correct horse battery")).text("accessToken");
        assertThat(api.get("/api/v1/listings/" + listing, null).text("status")).isEqualTo("PAUSED"); // still paused
        assertThat(api.post("/api/v1/vendor/listings/" + listing + "/publish", null, token).status()).isEqualTo(200);
    }

    @Test
    void losingThreeDisputesFlagsTheSellerOnce() {
        Seller seller = seller();
        String admin = adminToken();
        String user = userId(seller.token());
        for (int i = 1; i <= 3; i++) {
            assertThat(reported(admin, user)).isNull();
            Buyer buyer = buyer();
            String order = paidOrder(seller, buyer, 5_000);
            api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token());
            String dispute = api.post("/api/v1/disputes", Map.of("orderId", order, "reason", "FAKE", "note", "Not real"), buyer.token()).text("id");
            assertThat(api.post("/api/v1/admin/disputes/" + dispute + "/resolve", Map.of("resolution", "REFUNDED_TO_BUYER", "note", "It is fake"), admin).status()).isEqualTo(200);
            int lost = i;
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                    assertThat(api.get("/api/v1/vendor/trust", seller.token()).body().get("disputesLost").asInt()).isEqualTo(lost));
        }
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(reported(admin, user)).isNotNull());
        JsonNode reports = reported(admin, user).get("reports");
        assertThat(reports.size()).isEqualTo(1);
        assertThat(reports.get(0).get("note").asString()).isEqualTo("Lost 3 disputes in 12 months as a seller.");
        // Nobody can file that reason themselves.
        assertThat(api.post("/api/v1/reports", Map.of("context", "STORE", "contextId", seller.vendorId(), "reason", "LOST_DISPUTES"), buyer().token()).code())
                .isEqualTo("BAD_REASON");
    }

    private JsonNode reported(String admin, String userId) {
        return api.get("/api/v1/admin/people", admin).body().valueStream().filter(p -> p.get("userId").asString().equals(userId))
                .findFirst().orElse(null);
    }
}
