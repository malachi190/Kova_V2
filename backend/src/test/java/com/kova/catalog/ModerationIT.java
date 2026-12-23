package com.kova.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.shared.storage.ObjectStorage;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

class ModerationIT extends IntegrationTest {

    static final String CASES = "/api/v1/admin/moderation/listings";
    static final String WORDS = "/api/v1/admin/moderation/banned-words";

    @Autowired
    JdbcClient jdbc;
    @Autowired
    ObjectStorage storage;

    Response report(String listing, String reason, @Nullable String token) {
        return api.post("/api/v1/listings/" + listing + "/reports", Map.of("reason", reason, "note", "Looks wrong"), token);
    }

    @Nullable JsonNode caseOf(String queue, String listing, String admin) {
        return api.get(CASES + "?queue=" + queue, admin).body().valueStream()
                .filter(c -> c.get("listing").get("id").asString().equals(listing)).findFirst().orElse(null);
    }

    String status(String listing) {
        return jdbc.sql("SELECT status FROM listings WHERE id = :id").param("id", UUID.fromString(listing)).query(String.class).single();
    }

    @Test
    void reportedListingIsTakenDownAndCanBeRestored() {
        Seller seller = seller();
        String listing = liveListing(seller, 20_000, 2);
        String admin = adminToken();
        Buyer one = buyer();

        assertThat(report(listing, "SCAM", null).status()).isEqualTo(401);
        assertThat(report(listing, "SCAM", seller.token()).code()).isEqualTo("OWN_LISTING");
        assertThat(report(UUID.randomUUID().toString(), "SCAM", one.token()).code()).isEqualTo("LISTING_NOT_FOUND");
        assertThat(report(listing, "SCAM", one.token()).status()).isEqualTo(204);
        assertThat(report(listing, "FAKE", one.token()).status()).isEqualTo(204); // again: still one report
        assertThat(report(listing, "PROHIBITED", buyer().token()).status()).isEqualTo(204);

        // Reports alone hide nothing.
        assertThat(api.get("/api/v1/listings/" + listing, null).status()).isEqualTo(200);
        assertThat(api.get(CASES, one.token()).status()).isEqualTo(403);
        JsonNode reported = caseOf("REPORTED", listing, admin);
        assertThat(reported.get("reports").valueStream().map(r -> r.get("reason").asString())).containsExactly("SCAM", "PROHIBITED");

        // An order paid before the removal must carry on.
        String order = api.post("/api/v1/orders", Map.of("listingId", listing, "quantity", 1, "delivery", ADDRESS), one.token()).text("id");
        paystack.pay(order);
        api.post("/api/v1/orders/" + order + "/verify-payment", null, one.token());

        assertThat(api.post(CASES + "/" + listing + "/take-down", Map.of("reason", " "), admin).status()).isEqualTo(400);
        assertThat(api.post(CASES + "/" + listing + "/take-down", Map.of("reason", "Copies of a brand."), admin).status()).isEqualTo(204);
        assertThat(api.post(CASES + "/" + listing + "/take-down", Map.of("reason", "Copies of a brand."), admin).code()).isEqualTo("LISTING_STATE");

        assertThat(caseOf("REPORTED", listing, admin)).isNull();
        JsonNode removed = caseOf("TAKEN_DOWN", listing, admin);
        assertThat(removed.get("takenDownReason").asString()).isEqualTo("Copies of a brand.");
        assertThat(removed.get("reports").size()).isEqualTo(2);
        assertThat(api.get("/api/v1/listings/" + listing, null).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/orders", Map.of("listingId", listing, "quantity", 1, "delivery", ADDRESS), one.token()).status())
                .isGreaterThanOrEqualTo(400);
        // The seller can't bring it back.
        assertThat(api.post("/api/v1/vendor/listings/" + listing + "/publish", null, seller.token()).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token()).status()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(jdbc.sql(
                        "SELECT count(*) FROM notifications WHERE kind = 'listing.taken-down' AND body LIKE '%Copies of a brand.%' AND title LIKE '%Vintage%' "
                                + "AND user_id = (SELECT id FROM users WHERE email = :e)").param("e", seller.email()).query(Long.class).single())
                .isEqualTo(1));

        assertThat(api.post(CASES + "/" + listing + "/restore", null, admin).status()).isEqualTo(204);
        assertThat(status(listing)).isEqualTo("PAUSED");
        assertThat(api.post(CASES + "/" + listing + "/restore", null, admin).code()).isEqualTo("LISTING_STATE");
        assertThat(api.post("/api/v1/vendor/listings/" + listing + "/publish", null, seller.token()).status()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.sql(
                        "SELECT count(*) FROM audit_log WHERE target_id = :id AND action IN ('catalog.listing-taken-down', 'catalog.listing-restored')")
                .param("id", listing).query(Long.class).single() == 2);
    }

    @Test
    void dismissingClosesReportsAndPeopleCanReportAgain() {
        String listing = liveListing(seller(), 20_000, 1);
        String admin = adminToken();
        Buyer buyer = buyer();
        report(listing, "MISLEADING", buyer.token());
        assertThat(api.post(CASES + "/" + listing + "/dismiss", null, admin).status()).isEqualTo(204);
        assertThat(caseOf("REPORTED", listing, admin)).isNull();
        assertThat(status(listing)).isEqualTo("ACTIVE");
        // Only admin removals can be restored; a new report opens the case again.
        assertThat(api.post(CASES + "/" + listing + "/restore", null, admin).code()).isEqualTo("LISTING_STATE");
        report(listing, "SCAM", buyer.token());
        assertThat(caseOf("REPORTED", listing, admin).get("reports").size()).isEqualTo(1);
    }

    @Test
    void bannedWordsAreRefusedOnCreateEditAndPublish() {
        String admin = adminToken();
        String word = "zorb" + UUID.randomUUID().toString().substring(0, 6);
        Seller seller = seller();
        Map<String, Object> body = new HashMap<>(listingBody(10_000, 1));
        body.put("description", "Comes with a " + word + "-Kit.");
        String live = liveListing(seller, body);
        api.post("/api/v1/vendor/listings/" + live + "/pause", null, seller.token());

        Response added = api.post(WORDS, Map.of("phrase", word.toUpperCase() + "  kit!"), admin);
        assertThat(added.status()).isEqualTo(201);
        assertThat(added.text("phrase")).isEqualTo(word + " kit");
        assertThat(api.post(WORDS, Map.of("phrase", word + " kit"), admin).code()).isEqualTo("ALREADY_BANNED");
        assertThat(api.post(WORDS, Map.of("phrase", "!!"), admin).code()).isEqualTo("BAD_PHRASE");

        assertThat(api.post("/api/v1/vendor/listings", body, seller.token()).code()).isEqualTo("BANNED_WORDS");
        assertThat(api.put("/api/v1/vendor/listings/" + live, body, seller.token()).code()).isEqualTo("BANNED_WORDS");
        assertThat(api.post("/api/v1/vendor/listings/" + live + "/publish", null, seller.token()).code()).isEqualTo("BANNED_WORDS");
        body.put("description", "Comes with a " + word + " kitten."); // whole words only
        assertThat(api.put("/api/v1/vendor/listings/" + live, body, seller.token()).status()).isEqualTo(200);

        assertThat(api.delete(WORDS + "/" + added.text("id"), admin).status()).isEqualTo(204);
        assertThat(api.delete(WORDS + "/" + added.text("id"), admin).code()).isEqualTo("PHRASE_NOT_FOUND");
    }

    @Test
    void photosGetAThumbnailThatGoesWithThem() {
        Seller seller = seller();
        String listing = liveListing(seller, 15_000, 1);
        String path = "/api/v1/vendor/listings/" + listing;
        await().atMost(Duration.ofSeconds(20)).until(() -> api.get(path, seller.token()).body().get("photos").get(0)
                .get("thumbUrl").asString().endsWith("_thumb.jpg"));
        JsonNode photo = api.get(path, seller.token()).body().get("photos").get(0);
        assertThat(photo.get("url").asString()).doesNotContain("_thumb");
        String key = jdbc.sql("SELECT thumb_key FROM listing_images WHERE id = :id").param("id", UUID.fromString(photo.get("id").asString()))
                .query(String.class).single();
        assertThat(storage.get(key).orElseThrow()).startsWith(0xFF, 0xD8);

        // Saving the listing afterwards keeps the thumbnail; removing the photo deletes it.
        api.post(path + "/photos/" + photo.get("id").asString() + "/cover", null, seller.token());
        assertThat(api.get(path, seller.token()).body().get("photos").get(0).get("thumbUrl").asString()).endsWith("_thumb.jpg");
        api.post(path + "/pause", null, seller.token());
        assertThat(api.delete(path + "/photos/" + photo.get("id").asString(), seller.token()).status()).isEqualTo(200);
        assertThat(storage.get(key)).isEmpty();
    }
}
