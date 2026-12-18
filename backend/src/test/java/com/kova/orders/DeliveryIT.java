package com.kova.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.ledger.api.Account;
import com.kova.ledger.api.Ledger;
import com.kova.orders.application.OrderSweeper;
import com.kova.shared.money.Money;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Release on proof of delivery (SYSTEM.md §9.4): delivery code, rider link, 24h check window, fallbacks. */
class DeliveryIT extends IntegrationTest {

    @Autowired
    Ledger ledger;

    @Autowired
    OrderSweeper sweeper;

    @Autowired
    JdbcClient jdbc;

    record Paid(Seller seller, Buyer buyer, String orderId) {
        UUID vendor() {
            return UUID.fromString(seller.vendorId());
        }
    }

    Paid paid(long naira) {
        Seller seller = seller();
        Buyer buyer = buyer();
        return new Paid(seller, buyer, paidOrder(seller, buyer, naira));
    }

    Response ship(Paid p, Map<String, Object> body) {
        return api.post("/api/v1/vendor/orders/" + p.orderId() + "/ship", body, p.seller().token());
    }

    Map<String, Object> rider(LocalDate expected) {
        Map<String, Object> b = new HashMap<>();
        b.put("method", "OWN_RIDER");
        b.put("expectedBy", expected.toString());
        return b;
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Africa/Lagos"));
    }

    String buyerCode(Paid p) {
        return api.get("/api/v1/orders/" + p.orderId(), p.buyer().token()).body().get("shipping").get("code").asString();
    }

    String status(Paid p) {
        return api.get("/api/v1/orders/" + p.orderId(), p.buyer().token()).text("status");
    }

    static String token(Response shipped) {
        return shipped.body().get("shipping").get("riderLinkPath").asString().replace("/deliver/", "");
    }

    static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    @Test
    void theRiderEntersTheBuyersCodeAndTheMoneyReleasesAfterTheCheckWindow() {
        Paid p = paid(8_000);
        // Only the buyer sees the code: not the seller, not admins.
        String code = buyerCode(p);
        assertThat(code).matches("\\d{6}");
        assertThat(api.get("/api/v1/vendor/orders?limit=5", p.seller().token()).body().get("items").get(0).get("shipping").get("code").isNull()).isTrue();
        assertThat(api.get("/api/v1/admin/orders/" + p.orderId(), adminToken()).body().get("order").get("shipping").get("code").isNull()).isTrue();

        // Shipping needs sensible details.
        assertThat(ship(p, Map.of("method", "COURIER")).code()).isEqualTo("CARRIER_REQUIRED");
        assertThat(ship(p, Map.of("method", "WAYBILL", "carrier", "ABC Transport")).code()).isEqualTo("WAYBILL_REQUIRED");
        assertThat(ship(p, rider(today().plusDays(8))).code()).isEqualTo("BAD_EXPECTED_DATE");
        assertThat(ship(p, rider(today().minusDays(1))).code()).isEqualTo("BAD_EXPECTED_DATE");

        Response shipped = ship(p, rider(today().plusDays(2)));
        assertThat(shipped.text("status")).isEqualTo("SHIPPED");
        String token = token(shipped);
        assertThat(token).hasSizeGreaterThan(40);
        // Never delivered: released 3 days after the expected date (end of that day, Lagos).
        Instant expected = Instant.parse(shipped.body().get("shipping").get("expectedBy").asString());
        assertThat(Instant.parse(shipped.text("autoReleaseAt"))).isEqualTo(expected.plus(3, ChronoUnit.DAYS));
        // The link isn't shown again later.
        assertThat(api.get("/api/v1/orders/" + p.orderId(), p.seller().token()).body().get("shipping").get("riderLinkPath").isNull()).isTrue();

        // The rider sees what's needed to hand over the parcel, no more.
        Response view = api.get("/api/v1/deliveries/" + token, null);
        assertThat(view.status()).isEqualTo(200);
        assertThat(view.text("buyerFirstName")).isEqualTo("Tunde");
        assertThat(view.text("city")).isEqualTo("Ikeja");
        assertThat(view.body().toString()).doesNotContain("+2348012345678", "Allen Avenue", code);
        assertThat(api.get("/api/v1/deliveries/not-a-real-token", null).code()).isEqualTo("LINK_NOT_FOUND");

        // A wrong code counts (even though the request fails); the right one marks it delivered.
        Response bad = api.post("/api/v1/deliveries/" + token + "/confirm", Map.of("code", wrong(code)), null);
        assertThat(bad.code()).isEqualTo("WRONG_CODE");
        assertThat(bad.body().get("detail").asString()).contains("4 tries left");
        Response ok = api.post("/api/v1/deliveries/" + token + "/confirm", Map.of("code", code), null);
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.text("status")).isEqualTo("DELIVERED");
        assertThat(status(p)).isEqualTo("DELIVERED");

        Response order = api.get("/api/v1/orders/" + p.orderId(), p.buyer().token());
        assertThat(order.body().get("shipping").get("deliveredVia").asString()).isEqualTo("RIDER_LINK");
        assertThat(order.body().get("shipping").get("code").isNull()).isTrue(); // no longer needed
        assertThat(Instant.parse(order.text("autoReleaseAt"))).isCloseTo(Instant.now().plus(24, ChronoUnit.HOURS), within(2, ChronoUnit.MINUTES));
        // The link is dead once used.
        assertThat(api.get("/api/v1/deliveries/" + token, null).code()).isEqualTo("LINK_NOT_FOUND");

        // Delivery is proven: "not received" is off the table, but a problem with the item can still be reported.
        assertThat(api.post("/api/v1/disputes", Map.of("orderId", p.orderId(), "reason", "NOT_RECEIVED", "note", "Never came"),
                p.buyer().token()).code()).isEqualTo("ALREADY_DELIVERED");

        // The check window: a reminder near the end, then the money releases.
        jdbc.sql("UPDATE orders SET auto_release_at = now() + interval '3 hours' WHERE id = :id").param("id", UUID.fromString(p.orderId())).update();
        sweeper.sendReminders();
        sweeper.sendReminders();
        assertThat(outbox("order.check-reminder", p)).isEqualTo(1);
        sweeper.autoRelease();
        assertThat(status(p)).isEqualTo("DELIVERED");
        jdbc.sql("UPDATE orders SET auto_release_at = now() - interval '1 minute' WHERE id = :id").param("id", UUID.fromString(p.orderId())).update();
        sweeper.autoRelease();
        assertThat(status(p)).isEqualTo("COMPLETED");
        assertThat(ledger.balance(Account.vendorAvailable(p.vendor()))).isEqualTo(Money.ofNaira(8_000));
        assertThat(outbox("order.delivered", p)).isEqualTo(1);
    }

    @Test
    void fiveWrongCodesLockEntryUntilAnAdminUnlocks() {
        Paid p = paid(5_000);
        String code = buyerCode(p);
        String token = token(ship(p, rider(today().plusDays(1))));
        for (int i = 0; i < 4; i++) {
            assertThat(api.post("/api/v1/deliveries/" + token + "/confirm", Map.of("code", wrong(code)), null).code()).isEqualTo("WRONG_CODE");
        }
        assertThat(api.post("/api/v1/deliveries/" + token + "/confirm", Map.of("code", wrong(code)), null).code()).isEqualTo("CODE_LOCKED");
        // Even the right code is refused now, on the link and from the seller.
        assertThat(api.post("/api/v1/deliveries/" + token + "/confirm", Map.of("code", code), null).code()).isEqualTo("CODE_LOCKED");
        assertThat(api.post("/api/v1/vendor/orders/" + p.orderId() + "/delivery-code", Map.of("code", code), p.seller().token()).code())
                .isEqualTo("CODE_LOCKED");
        assertThat(api.get("/api/v1/deliveries/" + token, null).body().get("codeLocked").asBoolean()).isTrue();
        // The buyer gets a security notice.
        await().atMost(Duration.ofSeconds(10)).until(() -> mailpit.count(p.buyer().email(), "Wrong delivery codes") == 1);

        String admin = adminToken();
        Response unlocked = api.post("/api/v1/admin/orders/" + p.orderId() + "/unlock-delivery-code", null, admin);
        assertThat(unlocked.body().get("order").get("shipping").get("codeLocked").asBoolean()).isFalse();
        // The seller handed it over in person.
        Response delivered = api.post("/api/v1/vendor/orders/" + p.orderId() + "/delivery-code", Map.of("code", " " + code + " "), p.seller().token());
        assertThat(delivered.text("status")).isEqualTo("DELIVERED");
        assertThat(delivered.body().get("shipping").get("deliveredVia").asString()).isEqualTo("SELLER");
    }

    @Test
    void theBuyerConfirmsReceiptThenAcceptsAndTheSellerIsPaidAtOnce() {
        Paid p = paid(6_000);
        ship(p, Map.of("method", "COURIER", "carrier", "GIG Logistics", "trackingNumber", "GIG-123", "expectedBy", today().plusDays(3).toString()));
        Response received = api.post("/api/v1/orders/" + p.orderId() + "/received", null, p.buyer().token());
        assertThat(received.text("status")).isEqualTo("DELIVERED");
        assertThat(received.body().get("shipping").get("deliveredVia").asString()).isEqualTo("BUYER");
        assertThat(received.body().get("shipping").get("carrier").asString()).isEqualTo("GIG Logistics");
        assertThat(api.post("/api/v1/orders/" + p.orderId() + "/received", null, p.buyer().token()).code()).isEqualTo("CANNOT_CONFIRM");
        assertThat(api.post("/api/v1/orders/" + p.orderId() + "/confirm", null, p.buyer().token()).text("status")).isEqualTo("COMPLETED");
        assertThat(ledger.balance(Account.vendorAvailable(p.vendor()))).isEqualTo(Money.ofNaira(6_000));
    }

    @Test
    void neverConfirmedOrdersAskTheBuyerThenReleaseThreeDaysAfterTheExpectedDate() {
        Paid p = paid(4_000);
        ship(p, rider(today()));
        UUID id = UUID.fromString(p.orderId());
        // The buyer can still say it never came while delivery isn't confirmed.
        jdbc.sql("UPDATE orders SET expected_by = now() - interval '1 minute' WHERE id = :id").param("id", id).update();
        sweeper.sendReminders();
        sweeper.sendReminders();
        assertThat(outbox("order.confirm-reminder", p)).isEqualTo(1);
        sweeper.autoRelease();
        assertThat(status(p)).isEqualTo("SHIPPED");
        jdbc.sql("UPDATE orders SET auto_release_at = now() - interval '1 minute' WHERE id = :id").param("id", id).update();
        sweeper.autoRelease();
        assertThat(status(p)).isEqualTo("COMPLETED");
    }

    @Test
    void aNewRiderLinkReplacesTheOldOneAndOnlyTheSellerCanAskForIt() {
        Paid p = paid(3_000);
        String first = token(ship(p, rider(today().plusDays(1))));
        assertThat(api.post("/api/v1/vendor/orders/" + p.orderId() + "/rider-link", null, seller().token()).status()).isEqualTo(404);
        String second = token(api.post("/api/v1/vendor/orders/" + p.orderId() + "/rider-link", null, p.seller().token()));
        assertThat(second).isNotEqualTo(first);
        assertThat(api.get("/api/v1/deliveries/" + first, null).code()).isEqualTo("LINK_NOT_FOUND");
        assertThat(api.get("/api/v1/deliveries/" + second, null).status()).isEqualTo(200);
        // Another seller can't enter codes on this order.
        assertThat(api.post("/api/v1/vendor/orders/" + p.orderId() + "/delivery-code", Map.of("code", buyerCode(p)), seller().token()).status())
                .isEqualTo(404);
        assertThat(api.post("/api/v1/deliveries/" + second + "/confirm", Map.of("code", "12ab56"), null).status()).isEqualTo(400);
    }

    long outbox(String type, Paid p) {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE type = :t AND payload->>'orderId' = :id")
                .param("t", type).param("id", p.orderId()).query(Long.class).single();
    }
}
