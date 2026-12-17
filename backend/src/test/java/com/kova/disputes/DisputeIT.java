package com.kova.disputes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.disputes.application.DisputeService;
import com.kova.ledger.api.Account;
import com.kova.ledger.api.Ledger;
import com.kova.orders.application.OrderSweeper;
import com.kova.shared.money.Money;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class DisputeIT extends IntegrationTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    Ledger ledger;

    @Autowired
    DisputeService disputes;

    @Autowired
    OrderSweeper sweeper;

    record Shipped(Seller seller, Buyer buyer, String orderId) {
    }

    Shipped shipped() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 12_000);
        api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token());
        return new Shipped(seller, buyer, order);
    }

    String photo(String token, String orderId) {
        return api.post("/api/v1/disputes/photos/uploads", Map.of("orderId", orderId, "contentType", "image/jpeg", "size", 50_000),
                token).text("key");
    }

    Response open(Shipped s, List<String> photos) {
        return api.post("/api/v1/disputes", Map.of("orderId", s.orderId(), "reason", "NOT_AS_DESCRIBED",
                "note", "The jacket is a different colour.", "photoKeys", photos), s.buyer().token());
    }

    String orderStatus(String id) {
        return jdbc.sql("SELECT status FROM orders WHERE id = :id").param("id", UUID.fromString(id)).query(String.class).single();
    }

    @Test
    void buyerOpensSellerRespondsAdminReleases() {
        Shipped s = shipped();
        Response opened = open(s, List.of(photo(s.buyer().token(), s.orderId())));
        assertThat(opened.status()).isEqualTo(201);
        assertThat(opened.text("status")).isEqualTo("AWAITING_SELLER");
        assertThat(opened.body().get("photos")).hasSize(1);
        assertThat(orderStatus(s.orderId())).isEqualTo("DISPUTED");
        assertThat(open(s, List.of()).code()).isEqualTo("DISPUTE_EXISTS");

        // auto-release is paused
        jdbc.sql("UPDATE orders SET auto_release_at = now() - interval '1 minute' WHERE id = :id")
                .param("id", UUID.fromString(s.orderId())).update();
        sweeper.autoRelease();
        assertThat(orderStatus(s.orderId())).isEqualTo("DISPUTED");

        String id = opened.text("id");
        assertThat(api.get("/api/v1/disputes/" + id, buyer().token()).status()).isEqualTo(404);
        assertThat(api.get("/api/v1/vendor/disputes", s.seller().token()).body().get(0).get("id").asString()).isEqualTo(id);
        Response responded = api.post("/api/v1/vendor/disputes/" + id + "/response", Map.of("note", "It's the colour in the photos.",
                "photoKeys", List.of(photo(s.seller().token(), s.orderId()))), s.seller().token());
        assertThat(responded.text("status")).isEqualTo("AWAITING_ADMIN");
        assertThat(responded.body().get("photos")).hasSize(2);

        String admin = adminToken();
        Response queue = api.get("/api/v1/admin/disputes", admin);
        assertThat(queue.body().toString()).contains(id);
        Response resolved = api.post("/api/v1/admin/disputes/" + id + "/resolve",
                Map.of("resolution", "RELEASED_TO_SELLER", "note", "Matches the listing photos."), admin);
        assertThat(resolved.body().get("dispute").get("status").asString()).isEqualTo("RESOLVED");
        assertThat(orderStatus(s.orderId())).isEqualTo("COMPLETED");
        assertThat(ledger.balance(Account.vendorAvailable(UUID.fromString(s.seller().vendorId())))).isEqualTo(Money.ofNaira(12_000));
        assertThat(api.get("/api/v1/admin/disputes/" + id, admin).body().get("buyerDisputesLost").asLong()).isEqualTo(1);
    }

    @Test
    void adminRefundsTheBuyerAfterTheSellerMissesTheDeadline() {
        Shipped s = shipped();
        String id = open(s, List.of()).text("id");
        jdbc.sql("UPDATE disputes SET respond_by = now() - interval '1 minute' WHERE id = :id").param("id", UUID.fromString(id)).update();
        assertThat(disputes.escalateOverdue()).isGreaterThanOrEqualTo(1);
        assertThat(api.post("/api/v1/vendor/disputes/" + id + "/response", Map.of("note", "late"), s.seller().token()).code())
                .isEqualTo("RESPONSE_CLOSED");

        String admin = adminToken();
        api.post("/api/v1/admin/disputes/" + id + "/resolve", Map.of("resolution", "REFUNDED_TO_BUYER", "note", "No response."), admin);
        await().atMost(Duration.ofSeconds(10)).until(() -> orderStatus(s.orderId()).equals("REFUNDED"));
        assertThat(ledger.balance(Account.vendorPending(UUID.fromString(s.seller().vendorId())))).isEqualTo(Money.ZERO);
        assertThat(api.get("/api/v1/orders/" + s.orderId(), s.buyer().token()).body().get("refund").get("amountKobo").asLong())
                .isEqualTo(1_200_000);
        assertThat(api.post("/api/v1/admin/disputes/" + id + "/resolve", Map.of("resolution", "RELEASED_TO_SELLER", "note", "x"), admin)
                .code()).isEqualTo("ALREADY_RESOLVED");
    }

    @Test
    void onlyShippedOrdersInsideTheWindow() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String paid = paidOrder(seller, buyer, 5_000);
        assertThat(api.post("/api/v1/disputes", Map.of("orderId", paid, "reason", "NOT_RECEIVED", "note", "Where is it?"),
                buyer.token()).code()).isEqualTo("CANNOT_DISPUTE");

        Shipped s = shipped();
        jdbc.sql("UPDATE orders SET auto_release_at = now() - interval '1 minute' WHERE id = :id")
                .param("id", UUID.fromString(s.orderId())).update();
        assertThat(open(s, List.of()).code()).isEqualTo("DISPUTE_WINDOW_CLOSED");
        assertThat(api.post("/api/v1/disputes", Map.of("orderId", s.orderId(), "reason", "FAKE", "note", "x"),
                buyer().token()).code()).isEqualTo("ORDER_NOT_FOUND");
    }
}
