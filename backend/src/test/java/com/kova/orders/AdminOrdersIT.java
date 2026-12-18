package com.kova.orders;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The admin Orders page: every order, filterable by status, and one order in full. */
class AdminOrdersIT extends IntegrationTest {

    @Test
    void adminListsOrdersAndSeesOneInFull() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = paidOrder(seller, buyer, 15_000);
        String admin = adminToken();

        assertThat(api.get("/api/v1/admin/orders", admin).body().get("items").toString()).contains(id);
        assertThat(api.get("/api/v1/admin/orders?status=PAID&status=SHIPPED", admin).body().get("items").toString()).contains(id);
        assertThat(api.get("/api/v1/admin/orders?status=COMPLETED", admin).body().get("items").toString()).doesNotContain(id);

        JsonNode one = api.get("/api/v1/admin/orders/" + id, admin).body();
        assertThat(one.get("buyerEmail").asString()).isEqualTo(buyer.email());
        assertThat(one.get("order").get("status").asString()).isEqualTo("PAID");
        assertThat(one.get("paidAmountKobo").asLong()).isEqualTo(one.get("order").get("totalKobo").asLong());
        assertThat(one.get("history").size()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void adminSearchesEveryOrderByRefEmailStoreOrItem() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String first = paidOrder(seller, buyer, 11_000);
        String second = paidOrder(seller, buyer, 12_000);
        String admin = adminToken();
        String ref = api.get("/api/v1/admin/orders/" + first, admin).body().get("order").get("ref").asString();
        String store = api.get("/api/v1/vendor/profile", seller.token()).text("storeName");

        assertThat(ids(api.get("/api/v1/admin/orders?q=" + ref.toLowerCase(), admin).body())).containsExactly(first);
        assertThat(ids(api.get("/api/v1/admin/orders?q=" + buyer.email(), admin).body())).containsExactly(second, first);
        assertThat(ids(api.get("/api/v1/admin/orders?q=" + store.substring(6), admin).body())).containsExactly(second, first);
        assertThat(ids(api.get("/api/v1/admin/orders?q=" + buyer.email() + "&status=COMPLETED", admin).body())).isEmpty();

        // One a page: the cursor walks to the end, newest first.
        JsonNode one = api.get("/api/v1/admin/orders?q=" + buyer.email() + "&limit=1", admin).body();
        assertThat(ids(one)).containsExactly(second);
        JsonNode two = api.get("/api/v1/admin/orders?q=" + buyer.email() + "&limit=1&cursor=" + one.get("nextCursor").asString(), admin).body();
        assertThat(ids(two)).containsExactly(first);
        assertThat(two.get("nextCursor").isNull()).isTrue();
        assertThat(api.get("/api/v1/admin/orders?cursor=nope", admin).code()).isEqualTo("BAD_CURSOR");
        assertThat(ids(api.get("/api/v1/admin/orders?q=100%25", admin).body())).doesNotContain(first, second);
    }

    @Test
    void sellerPagesAndSearchesOnlyTheirOwnOrders() {
        Seller seller = seller();
        Seller other = seller();
        Buyer buyer = buyer();
        String a = paidOrder(seller, buyer, 11_000);
        String b = paidOrder(seller, buyer, 12_000);
        String c = paidOrder(seller, buyer, 13_000);
        String theirs = paidOrder(other, buyer, 14_000);

        List<String> walked = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = api.get("/api/v1/vendor/orders?limit=2" + (cursor == null ? "" : "&cursor=" + cursor), seller.token()).body();
            walked.addAll(ids(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asString();
        } while (cursor != null);
        assertThat(walked).containsExactly(c, b, a);

        String ref = api.get("/api/v1/vendor/orders?limit=1", seller.token()).body().get("items").get(0).get("ref").asString();
        assertThat(ids(api.get("/api/v1/vendor/orders?q=" + ref, seller.token()).body())).containsExactly(c);
        assertThat(ids(api.get("/api/v1/vendor/orders?q=Tunde", seller.token()).body())).containsExactly(c, b, a); // delivery name
        assertThat(ids(api.get("/api/v1/vendor/orders?q=" + buyer.email(), seller.token()).body())).isEmpty(); // not for sellers
        assertThat(walked).doesNotContain(theirs);
    }

    static List<String> ids(JsonNode page) {
        return page.get("items").valueStream().map(o -> o.get("id").asString()).toList();
    }

    @Test
    void buyersAndSellersCannotSeeIt() {
        Seller seller = seller();
        Buyer buyer = buyer();
        assertThat(api.get("/api/v1/admin/orders", buyer.token()).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/admin/orders", seller.token()).status()).isEqualTo(403);
    }
}
