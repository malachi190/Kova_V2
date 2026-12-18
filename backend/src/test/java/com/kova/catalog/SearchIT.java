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
        assertThat(page.get("nextCursor").isNull()).isFalse();
        assertThat(page.get("items").get(0).get("category").asString()).isNotBlank();
        assertThat(api.get("/api/v1/listings/search?q=" + "x".repeat(101), null).code()).isEqualTo("QUERY_TOO_LONG");
        assertThat(api.get("/api/v1/vendor/listings/" + draft, seller.token()).body().get("category").asString()).isEqualTo("PHONES_TABLETS");
    }

    /** Every listing exactly once, in order, however the results are sorted; no page limit. */
    @Test
    void loadMoreWalksEveryResultOnceInEverySort() {
        Seller seller = seller();
        long[] prices = {30_000, 10_000, 50_000, 20_000, 40_000};
        for (int i = 0; i < prices.length; i++) {
            liveListing(seller, body("Item " + i + " " + word, "ELECTRONICS", prices[i], "Lagos", "NEW"));
        }
        // One listing sells out: it must come after all available ones.
        Map<String, Object> lastOne = body("Last one " + word, "ELECTRONICS", 1_000, "Lagos", "NEW");
        lastOne.put("stock", 1);
        String soldOut = liveListing(seller, lastOne);
        Buyer buyer = buyer();
        String order = api.post("/api/v1/orders", Map.of("listingId", soldOut, "quantity", 1, "delivery", ADDRESS), buyer.token()).text("id");
        paystack.pay(order);
        api.post("/api/v1/orders/" + order + "/verify-payment", null, buyer.token());

        for (String sort : List.of("NEWEST", "PRICE_LOW", "PRICE_HIGH", "RELEVANCE")) {
            List<JsonNode> all = walk("q=" + word + "&sort=" + sort + "&limit=2");
            assertThat(all).as(sort).hasSize(6);
            assertThat(all.stream().map(i -> i.get("id").asString()).distinct()).as(sort).hasSize(6);
            assertThat(all.getLast().get("status").asString()).as(sort).isEqualTo("SOLD_OUT");
            List<Long> available = all.subList(0, 5).stream().map(i -> i.get("priceKobo").asLong()).toList();
            if (sort.equals("PRICE_LOW")) {
                assertThat(available).isSorted();
            }
            if (sort.equals("PRICE_HIGH")) {
                assertThat(available.reversed()).isSorted();
            }
        }
        assertThat(walk("q=" + word + "&sort=NEWEST&limit=2").getFirst().get("title").asString()).isEqualTo("Item 4 " + word);
    }

    @Test
    void aBadOrMismatchedCursorStartsOver() {
        assertThat(api.get("/api/v1/listings/search?cursor=not-a-cursor", null).code()).isEqualTo("BAD_CURSOR");
        Seller seller = seller();
        liveListing(seller, body("A " + word, "OTHER", 1_000, "Lagos", "NEW"));
        liveListing(seller, body("B " + word, "OTHER", 2_000, "Lagos", "NEW"));
        String next = api.get("/api/v1/listings/search?q=" + word + "&sort=NEWEST&limit=1", null).text("nextCursor");
        assertThat(api.get("/api/v1/listings/search?q=" + word + "&sort=PRICE_LOW&cursor=" + next, null).code()).isEqualTo("BAD_CURSOR");
    }

    /** Follows nextCursor to the end; checks total is on the first page only. */
    List<JsonNode> walk(String query) {
        List<JsonNode> all = new java.util.ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 20; page++) {
            JsonNode body = api.get("/api/v1/listings/search?" + query + (cursor == null ? "" : "&cursor=" + cursor), null).body();
            assertThat(body.get("total").isNull()).isEqualTo(cursor != null);
            body.get("items").forEach(all::add);
            JsonNode next = body.get("nextCursor");
            if (next == null || next.isNull()) {
                return all;
            }
            cursor = next.asString();
        }
        throw new AssertionError("Paging never ended");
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
