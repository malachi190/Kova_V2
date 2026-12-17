package com.kova.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class SearchIT extends IntegrationTest {

    /** A made-up word, so other tests' listings never match. */
    final String word = "zq" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

    Map<String, Object> body(String title, String category, long naira, String state, String condition) {
        Map<String, Object> b = new HashMap<>(listingBody(naira, 2));
        b.put("title", title);
        b.put("description", "Clean, tested, " + word + " edition.");
        b.put("category", category);
        b.put("state", state);
        b.put("condition", condition);
        return b;
    }

    List<String> titles(String query) {
        JsonNode page = api.get("/api/v1/listings/search?" + query, null).body();
        return page.get("items").valueStream().map(i -> i.get("title").asString()).toList();
    }

    @Test
    void searchesWordsWithFiltersSortsAndTypos() {
        Seller seller = seller();
        liveListing(seller, body("Samsung Galaxy A54 " + word, "PHONES_TABLETS", 210_000, "Lagos", "USED"));
        liveListing(seller, body("iPhone 13 Pro " + word, "PHONES_TABLETS", 450_000, "Abuja", "LIKE_NEW"));
        liveListing(seller, body("Leather sofa " + word, "HOME", 380_000, "Lagos", "NEW"));
        String draft = api.post("/api/v1/vendor/listings", body("Draft iPhone " + word, "PHONES_TABLETS", 1_000, "Lagos", "NEW"),
                seller.token()).text("id");

        assertThat(titles("q=" + word)).hasSize(3).noneMatch(t -> t.startsWith("Draft"));
        assertThat(titles("q=" + word + "&category=PHONES_TABLETS&sort=PRICE_LOW"))
                .containsExactly("Samsung Galaxy A54 " + word, "iPhone 13 Pro " + word);
        assertThat(titles("q=" + word + "&sort=PRICE_HIGH").getFirst()).startsWith("iPhone");
        assertThat(titles("q=" + word + "&state=Lagos&condition=NEW")).containsExactly("Leather sofa " + word);
        assertThat(titles("q=" + word + "&minPriceKobo=30000000&maxPriceKobo=40000000")).containsExactly("Leather sofa " + word);
        // "iphone" ranks the iPhone first; a typo in a title word still finds it.
        assertThat(titles("q=iphone " + word).getFirst()).startsWith("iPhone");
        assertThat(titles("q=samsng&limit=48")).contains("Samsung Galaxy A54 " + word); // missing letter
        assertThat(titles("q=leathr " + word)).first().isEqualTo("Leather sofa " + word);

        JsonNode page = api.get("/api/v1/listings/search?q=" + word + "&limit=2", null).body();
        assertThat(page.get("total").asLong()).isEqualTo(3);
        assertThat(page.get("hasMore").asBoolean()).isTrue();
        assertThat(page.get("items").get(0).get("category").asString()).isNotBlank();
        assertThat(api.get("/api/v1/listings/search?q=" + "x".repeat(101), null).code()).isEqualTo("QUERY_TOO_LONG");
        assertThat(api.get("/api/v1/vendor/listings/" + draft, seller.token()).body().get("category").asString()).isEqualTo("PHONES_TABLETS");
    }

    @Test
    void categoriesCountListingsForSale() {
        JsonNode before = api.get("/api/v1/listings/categories", null).body();
        Seller seller = seller();
        liveListing(seller, body("Baby stroller " + word, "BABY_KIDS", 60_000, "Lagos", "USED"));
        JsonNode after = api.get("/api/v1/listings/categories", null).body();
        assertThat(after.size()).isEqualTo(12);
        assertThat(count(after, "BABY_KIDS") - count(before, "BABY_KIDS")).isEqualTo(1);
        assertThat(after.get(0).get("label").asString()).isEqualTo("Phones & tablets");
        // No category given → Other.
        String id = api.post("/api/v1/vendor/listings", listingBody(5_000, 1), seller.token()).text("id");
        assertThat(api.get("/api/v1/vendor/listings/" + id, seller.token()).body().get("category").asString()).isEqualTo("OTHER");
    }

    static long count(JsonNode categories, String code) {
        return categories.valueStream().filter(c -> c.get("code").asString().equals(code)).findFirst().orElseThrow().get("liveListings").asLong();
    }
}
