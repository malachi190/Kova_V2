package com.kova.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** The admin escrow page follows real money: held → released → withdrawn → paid out. */
class EscrowIT extends IntegrationTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void totalsAndSellersFollowTheMoney() {
        String admin = adminToken();
        JsonNode before = api.get("/api/v1/admin/escrow", admin).body();

        Seller seller = seller();
        paidOrder(seller, buyer(), 20_000);     // held
        completedSale(seller, 15_000);           // released
        String withdrawal = withdraw(seller, 10_000);
        await().atMost(Duration.ofSeconds(10)).until(() -> status(withdrawal).equals("SUCCEEDED"));

        JsonNode after = api.get("/api/v1/admin/escrow", admin).body();
        assertThat(delta(before, after, "heldKobo")).isEqualTo(2_000_000);
        assertThat(delta(before, after, "releasedKobo")).isEqualTo(1_500_000);
        assertThat(delta(before, after, "availableKobo")).isEqualTo(500_000);
        assertThat(delta(before, after, "processingKobo")).isZero();
        assertThat(delta(before, after, "paidOutKobo")).isEqualTo(1_000_000);
        assertThat(delta(before, after, "feeRevenueKobo")).isPositive();

        String store = api.get("/api/v1/vendor/profile", seller.token()).text("storeName");
        JsonNode row = api.get("/api/v1/admin/escrow/sellers?q=" + store, admin).body().get("items").get(0);
        assertThat(row.get("storeName").asString()).isEqualTo(store);
        assertThat(row.get("heldKobo").asLong()).isEqualTo(2_000_000);
        assertThat(row.get("availableKobo").asLong()).isEqualTo(500_000);
        assertThat(row.get("processingKobo").asLong()).isZero();
        assertThat(row.get("paidOutKobo").asLong()).isEqualTo(1_000_000);
        assertThat(row.get("releasedKobo").asLong()).isEqualTo(1_500_000);
        assertThat(row.get("owedKobo").asLong()).isEqualTo(2_500_000);

        assertThat(ids(api.get("/api/v1/admin/escrow/sellers?filter=PROCESSING&q=" + store, admin).body())).isEmpty();
        assertThat(ids(api.get("/api/v1/admin/escrow/sellers?filter=PAID_OUT&q=" + store, admin).body())).containsExactly(seller.vendorId());
        assertThat(ids(api.get("/api/v1/admin/escrow/sellers?q=no-such-store-" + UUID.randomUUID(), admin).body())).isEmpty();
    }

    @Test
    void sellersPageLargestFirstWithoutRepeats() {
        String admin = adminToken();
        Seller small = seller();
        Seller big = seller();
        paidOrder(small, buyer(), 3_000);
        paidOrder(big, buyer(), 90_000);

        List<String> seen = new ArrayList<>();
        List<Long> held = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = api.get("/api/v1/admin/escrow/sellers?filter=HELD&limit=3" + (cursor == null ? "" : "&cursor=" + cursor), admin).body();
            page.get("items").forEach(r -> {
                seen.add(r.get("vendorId").asString());
                held.add(r.get("heldKobo").asLong());
            });
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asString();
        } while (cursor != null);

        assertThat(seen).doesNotHaveDuplicates().contains(small.vendorId(), big.vendorId());
        assertThat(held.reversed()).isSorted();
        assertThat(held).allMatch(h -> h > 0);
        assertThat(seen.indexOf(big.vendorId())).isLessThan(seen.indexOf(small.vendorId()));

        String cursorForHeld = api.get("/api/v1/admin/escrow/sellers?filter=HELD&limit=1", admin).text("nextCursor");
        assertThat(api.get("/api/v1/admin/escrow/sellers?filter=PAID_OUT&cursor=" + cursorForHeld, admin).code()).isEqualTo("BAD_CURSOR");
        assertThat(api.get("/api/v1/admin/escrow", small.token()).status()).isEqualTo(403);
    }

    static long delta(JsonNode before, JsonNode after, String field) {
        return after.get(field).asLong() - before.get(field).asLong();
    }

    static List<String> ids(JsonNode page) {
        return page.get("items").valueStream().map(r -> r.get("vendorId").asString()).toList();
    }

    String withdraw(Seller s, long naira) {
        api.post("/api/v1/vendor/wallet/withdrawals/code", null, s.token());
        String code = mailpit.latestEmailCode(s.email());
        JsonNode body = RestClient.create("http://localhost:" + port).post().uri("/api/v1/vendor/wallet/withdrawals")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + s.token()).header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("amountKobo", naira * 100, "code", code))
                .retrieve().body(JsonNode.class);
        return body.get("id").asString();
    }

    String status(String withdrawalId) {
        return jdbc.sql("SELECT status FROM withdrawals WHERE id = :id").param("id", UUID.fromString(withdrawalId))
                .query(String.class).single();
    }
}
