package com.kova.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.payments.api.PayoutGateway.TransferStatus;
import com.kova.payments.infrastructure.SimulatedPayoutGateway;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

class WalletIT extends IntegrationTest {

    @Autowired
    SimulatedPayoutGateway transfers;

    @Autowired
    JdbcClient jdbc;

    @AfterEach
    void reset() {
        transfers.nextOutcome(TransferStatus.SUCCESS);
    }

    JsonNode wallet(Seller s) {
        return api.get("/api/v1/vendor/wallet", s.token()).body();
    }

    String code(Seller s) {
        assertThat(api.post("/api/v1/vendor/wallet/withdrawals/code", null, s.token()).status()).isEqualTo(202);
        return mailpit.latestEmailCode(s.email());
    }

    Response withdraw(Seller s, long naira, String code, String key) {
        var response = RestClient.create("http://localhost:" + port).post().uri("/api/v1/vendor/wallet/withdrawals")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + s.token()).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("amountKobo", naira * 100, "code", code))
                .retrieve().onStatus(st -> true, (q, r) -> {
                }).toEntity(JsonNode.class);
        return new Response(response.getStatusCode().value(), response.getBody(), response.getHeaders());
    }

    String withdrawalStatus(String id) {
        return jdbc.sql("SELECT status FROM withdrawals WHERE id = :id").param("id", UUID.fromString(id))
                .query(String.class).single();
    }

    @Test
    void balancesFollowTheOrderAndAWithdrawalPaysOut() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 20_000);
        assertThat(wallet(seller).get("pendingKobo").asLong()).isEqualTo(2_000_000);
        assertThat(wallet(seller).get("availableKobo").asLong()).isZero();
        api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token());
        api.post("/api/v1/orders/" + order + "/confirm", null, buyer.token());
        assertThat(wallet(seller).get("availableKobo").asLong()).isEqualTo(2_000_000);
        assertThat(wallet(seller).get("payoutAccount").get("accountNumber").asString()).isEqualTo("******6781");

        String code = code(seller);
        assertThat(withdraw(seller, 500, code, "k1").code()).isEqualTo("BELOW_MINIMUM");
        assertThat(withdraw(seller, 30_000, code, "k2").code()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(withdraw(seller, 15_000, "000000".equals(code) ? "111111" : "000000", "k3").code()).isEqualTo("INVALID_CODE");

        code = code(seller);
        Response w = withdraw(seller, 15_000, code, "k4");
        assertThat(w.status()).isEqualTo(200);
        String id = w.text("id");
        await().atMost(Duration.ofSeconds(10)).until(() -> withdrawalStatus(id).equals("SUCCEEDED"));
        JsonNode after = wallet(seller);
        assertThat(after.get("availableKobo").asLong()).isEqualTo(500_000);
        assertThat(after.get("processingKobo").asLong()).isZero();
        assertThat(after.get("withdrawals").get(0).get("transferCostKobo").asLong()).isEqualTo(7_500);

        // same key again: the same withdrawal, nothing new (even with a used code)
        assertThat(withdraw(seller, 15_000, code, "k4").text("id")).isEqualTo(id);
        assertThat(wallet(seller).get("withdrawals")).hasSize(1);

        JsonNode statement = api.get("/api/v1/vendor/wallet/statement", seller.token()).body().get("items");
        assertThat(statement.toString()).contains("BUYER_PAID", "RELEASE", "WITHDRAWAL_REQUESTED", "WITHDRAWAL_SUCCEEDED");
    }

    @Test
    void aFailedTransferPutsTheMoneyBack() {
        Seller seller = seller();
        completedSale(seller, 10_000);
        transfers.nextOutcome(TransferStatus.FAILED);
        String id = withdraw(seller, 10_000, code(seller), UUID.randomUUID().toString()).text("id");
        await().atMost(Duration.ofSeconds(10)).until(() -> withdrawalStatus(id).equals("FAILED"));
        assertThat(wallet(seller).get("availableKobo").asLong()).isEqualTo(1_000_000);
    }

    @Test
    void oneWithdrawalAtATimeAndAPendingTransferSettlesByWebhook() throws Exception {
        Seller seller = seller();
        completedSale(seller, 10_000);
        transfers.nextOutcome(TransferStatus.PENDING);
        String id = withdraw(seller, 4_000, code(seller), UUID.randomUUID().toString()).text("id");
        await().atMost(Duration.ofSeconds(10)).until(() -> withdrawalStatus(id).equals("PROCESSING"));
        assertThat(withdraw(seller, 1_000, code(seller), UUID.randomUUID().toString()).code()).isEqualTo("WITHDRAWAL_IN_PROGRESS");

        transfers.settle(id, TransferStatus.SUCCESS);
        String body = "{\"event\":\"transfer.success\",\"data\":{\"id\":123,\"status\":\"success\",\"reference\":\"" + id + "\"}}";
        assertThat(webhook(body)).isEqualTo(200);
        await().atMost(Duration.ofSeconds(10)).until(() -> withdrawalStatus(id).equals("SUCCEEDED"));
    }

    @Test
    void doubleClickMakesOneWithdrawal() throws Exception {
        Seller seller = seller();
        completedSale(seller, 10_000);
        String code = code(seller);
        String key = UUID.randomUUID().toString();
        List<Callable<Response>> clicks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            clicks.add(() -> withdraw(seller, 2_000, code, key));
        }
        List<String> ids = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (Future<Response> f : pool.invokeAll(clicks)) {
                Response r = f.get();
                if (r.status() == 200) {
                    ids.add(r.text("id"));
                }
            }
        }
        assertThat(ids).isNotEmpty();
        assertThat(ids).allMatch(ids.getFirst()::equals);
        assertThat(jdbc.sql("SELECT count(*) FROM withdrawals WHERE vendor_id = :v").param("v", UUID.fromString(seller.vendorId()))
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void largeWithdrawalsNeedAnAdmin() {
        Seller seller = seller();
        jdbc.sql("UPDATE vendor_profiles SET tier = 'STANDARD' WHERE id = :id").param("id", UUID.fromString(seller.vendorId())).update();
        completedSale(seller, 600_000);
        String id = withdraw(seller, 550_000, code(seller), UUID.randomUUID().toString()).text("id");
        assertThat(withdrawalStatus(id)).isEqualTo("AWAITING_APPROVAL");
        assertThat(wallet(seller).get("processingKobo").asLong()).isEqualTo(55_000_000);

        String admin = adminToken();
        assertThat(api.get("/api/v1/admin/withdrawals", admin).body().toString()).contains(id);
        assertThat(api.get("/api/v1/admin/withdrawals", seller.token()).status()).isEqualTo(403);
        Response rejected = api.post("/api/v1/admin/withdrawals/" + id + "/reject", Map.of("reason", "Checking the account"), admin);
        assertThat(rejected.body().get("withdrawal").get("status").asString()).isEqualTo("REJECTED");
        assertThat(wallet(seller).get("availableKobo").asLong()).isEqualTo(60_000_000);

        String second = withdraw(seller, 550_000, code(seller), UUID.randomUUID().toString()).text("id");
        api.post("/api/v1/admin/withdrawals/" + second + "/approve", null, admin);
        await().atMost(Duration.ofSeconds(10)).until(() -> withdrawalStatus(second).equals("SUCCEEDED"));
        assertThat(wallet(seller).get("availableKobo").asLong()).isEqualTo(5_000_000);
    }
}
