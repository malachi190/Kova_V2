package com.kova.orders;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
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
    void buyersAndSellersCannotSeeIt() {
        Seller seller = seller();
        Buyer buyer = buyer();
        assertThat(api.get("/api/v1/admin/orders", buyer.token()).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/admin/orders", seller.token()).status()).isEqualTo(403);
    }
}
