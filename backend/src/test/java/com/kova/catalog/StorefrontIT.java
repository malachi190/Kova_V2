package com.kova.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class StorefrontIT extends IntegrationTest {

    @Test
    void aStorePageShowsOnlyItsOwnLiveListings() {
        Seller ada = seller();
        String first = liveListing(ada, 5_000, 1);
        String second = liveListing(ada, 6_000, 1);
        api.post("/api/v1/vendor/listings", listingBody(7_000, 1), ada.token()); // a draft
        liveListing(seller(), 8_000, 1);

        JsonNode store = api.get("/api/v1/stores/" + ada.vendorId(), null).body();
        assertThat(store.get("liveListings").asInt()).isEqualTo(2);
        assertThat(store.get("completedOrders").asInt()).isZero();
        assertThat(store.toString()).doesNotContain(ada.email()).doesNotContain("6781");

        JsonNode page = api.get("/api/v1/listings/search?store=" + ada.vendorId() + "&limit=1", null).body();
        assertThat(page.get("total").asInt()).isEqualTo(2);
        assertThat(page.get("items").get(0).get("id").asString()).isEqualTo(second);
        JsonNode next = api.get("/api/v1/listings/search?store=" + ada.vendorId() + "&limit=1&cursor=" + page.get("nextCursor").asString(), null).body();
        assertThat(next.get("items").get(0).get("id").asString()).isEqualTo(first);
        assertThat(next.get("nextCursor").isNull()).isTrue();
    }

    @Test
    void onlyVerifiedSellersHaveOne() {
        assertThat(api.get("/api/v1/stores/" + UUID.randomUUID(), null).code()).isEqualTo("STORE_NOT_FOUND");
        String email = uniqueEmail();
        api.post("/api/v1/auth/vendor/signup", Map.of("email", email, "phone", uniquePhone(), "password", "correct horse battery"));
        String token = api.post("/api/v1/auth/vendor/signup/verify", Map.of("email", email, "code", mailpit.latestEmailCode(email))).text("accessToken");
        String id = api.post("/api/v1/vendor/profile", Map.of("storeName", "Unverified " + UUID.randomUUID().toString().substring(0, 8),
                "firstName", "Ada", "lastName", "Obi"), token).text("id");
        assertThat(api.get("/api/v1/stores/" + id, null).status()).isEqualTo(404);
    }
}
