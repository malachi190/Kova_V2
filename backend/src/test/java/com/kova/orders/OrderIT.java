package com.kova.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.ledger.api.Account;
import com.kova.ledger.api.Ledger;
import com.kova.orders.application.OrderSweeper;
import com.kova.payments.api.PaymentGateway.RefundStatus;
import com.kova.payments.api.PaystackFees;
import com.kova.payments.infrastructure.SimulatedPaymentGateway;
import com.kova.shared.money.Money;
import com.kova.support.Api.Response;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

class OrderIT extends IntegrationTest {

    static final Map<String, Object> ADDRESS = Map.of("name", "Tunde Bakare", "phone", "+2348012345678",
            "address", "12 Allen Avenue", "city", "Ikeja", "state", "Lagos");

    @Autowired
    SimulatedPaymentGateway paystack;

    @Autowired
    Ledger ledger;

    @Autowired
    OrderSweeper sweeper;

    @Autowired
    JdbcClient jdbc;

    // ---- helpers ------------------------------------------------------------------------------------

    Response place(Buyer buyer, String listingId, int quantity) {
        return api.post("/api/v1/orders", Map.of("listingId", listingId, "quantity", quantity, "delivery", ADDRESS),
                buyer.token());
    }

    /** Buyer pays on (simulated) Paystack and comes back. */
    Response pay(Buyer buyer, String orderId) {
        paystack.pay(orderId);
        return api.post("/api/v1/orders/" + orderId + "/verify-payment", null, buyer.token());
    }

    record Paid(Seller seller, Buyer buyer, String listingId, String orderId) {
        UUID vendor() {
            return UUID.fromString(seller.vendorId());
        }
    }

    Paid paidOrder(long priceNaira) {
        Seller seller = seller();
        String listing = liveListing(seller, priceNaira, 5);
        Buyer buyer = buyer();
        String order = place(buyer, listing, 1).text("id");
        assertThat(pay(buyer, order).text("status")).isEqualTo("PAID");
        return new Paid(seller, buyer, listing, order);
    }

    Response order(String id, String token) {
        return api.get("/api/v1/orders/" + id, token);
    }

    void shift(String orderId, String column) {
        jdbc.sql("UPDATE orders SET " + column + " = now() - interval '1 minute' WHERE id = :id")
                .param("id", UUID.fromString(orderId)).update();
    }

    String status(String orderId) {
        return jdbc.sql("SELECT status FROM orders WHERE id = :id").param("id", UUID.fromString(orderId))
                .query(String.class).single();
    }

    void awaitStatus(String orderId, String status) {
        await().atMost(Duration.ofSeconds(10)).until(() -> status(orderId).equals(status));
    }

    // ---- tests --------------------------------------------------------------------------------------

    @Test
    void escrowHappyPath() {
        Seller seller = seller();
        String listing = liveListing(seller, 25_000, 3);
        Buyer buyer = buyer();

        Response quote = api.get("/api/v1/orders/quote?listingId=" + listing + "&quantity=1", null);
        assertThat(quote.body().get("serviceFeeKobo").asLong()).isEqualTo(112_500);
        assertThat(quote.body().get("totalKobo").asLong()).isEqualTo(2_612_500);

        Response placed = place(buyer, listing, 1);
        assertThat(placed.status()).isEqualTo(201);
        assertThat(placed.text("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(placed.text("ref")).startsWith("KV-");
        assertThat(placed.text("checkoutUrl")).contains(placed.text("id"));
        assertThat(placed.body().get("totalKobo").asLong()).isEqualTo(2_612_500);
        String id = placed.text("id");
        UUID vendor = UUID.fromString(seller.vendorId());

        // the seller sees the order but not the address until it's paid
        Response sellerView = order(id, seller.token());
        assertThat(sellerView.body().get("delivery").isNull()).isTrue();
        assertThat(api.get("/api/v1/listings/" + listing, null).body().get("stock").asInt()).isEqualTo(2);
        // verifying before paying changes nothing
        assertThat(api.post("/api/v1/orders/" + id + "/verify-payment", null, buyer.token()).text("status"))
                .isEqualTo("PENDING_PAYMENT");

        Response paid = pay(buyer, id);
        assertThat(paid.text("status")).isEqualTo("PAID");
        assertThat(paid.text("shipBy")).isNotBlank();
        assertThat(ledger.balance(Account.vendorPending(vendor))).isEqualTo(Money.ofNaira(25_000));
        assertThat(order(id, seller.token()).body().get("delivery").get("address").asString()).isEqualTo("12 Allen Avenue");
        // verifying again is harmless
        assertThat(api.post("/api/v1/orders/" + id + "/verify-payment", null, buyer.token()).text("status")).isEqualTo("PAID");
        assertThat(ledger.balance(Account.vendorPending(vendor))).isEqualTo(Money.ofNaira(25_000));

        assertThat(api.post("/api/v1/orders/" + id + "/confirm", null, buyer.token()).code()).isEqualTo("CANNOT_CONFIRM");
        Response shipped = api.post("/api/v1/vendor/orders/" + id + "/ship", Map.of("trackingNote", "GIG 123"), seller.token());
        assertThat(shipped.text("status")).isEqualTo("SHIPPED");
        assertThat(shipped.text("autoReleaseAt")).isNotBlank();

        Response done = api.post("/api/v1/orders/" + id + "/confirm", null, buyer.token());
        assertThat(done.text("status")).isEqualTo("COMPLETED");
        assertThat(ledger.balance(Account.vendorPending(vendor))).isEqualTo(Money.ZERO);
        assertThat(ledger.balance(Account.vendorAvailable(vendor))).isEqualTo(Money.ofNaira(25_000));

        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("SELECT completed_orders FROM vendor_profiles WHERE id = :id")
                .param("id", vendor).query(Integer.class).single() == 1);
        assertThat(api.get("/api/v1/orders", buyer.token()).body().get("items").get(0).get("id").asString()).isEqualTo(id);
        assertThat(api.get("/api/v1/vendor/orders/summary", seller.token()).body().get("salesLast30DaysKobo").asLong())
                .isEqualTo(2_500_000);
        assertThat(jdbc.sql("SELECT count(*) FROM order_events WHERE order_id = :id").param("id", UUID.fromString(id))
                .query(Long.class).single()).isEqualTo(4);
    }

    @Test
    void signedWebhookMarksTheOrderPaid() throws Exception {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = place(buyer, liveListing(seller, 5_000, 1), 1).text("id");
        paystack.pay(id);

        String body = "{\"event\":\"charge.success\",\"data\":{\"id\":9001,\"status\":\"success\",\"reference\":\"" + id + "\"}}";
        assertThat(webhook(body, "wrong-signature")).isEqualTo(401);
        assertThat(webhook(body, sign(body))).isEqualTo(200);
        assertThat(webhook(body, sign(body))).isEqualTo(200); // duplicate: stored once
        awaitStatus(id, "PAID");
        assertThat(jdbc.sql("SELECT count(*) FROM payment_webhook_events WHERE reference = :r").param("r", id)
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void aWrongAmountIsHeldForAnAdminWithoutTouchingTheLedger() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String id = place(buyer, liveListing(seller, 5_000, 1), 1).text("id");
        paystack.pay(id, Money.ofNaira(100));
        Response verified = api.post("/api/v1/orders/" + id + "/verify-payment", null, buyer.token());
        assertThat(verified.text("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(verified.body().get("paymentHeld").asBoolean()).isTrue();
        assertThat(ledger.balance(Account.vendorPending(UUID.fromString(seller.vendorId())))).isEqualTo(Money.ZERO);

        // the expiry job leaves it alone
        shift(id, "expires_at");
        sweeper.expireCheckouts();
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");

        String admin = adminToken();
        assertThat(api.get("/api/v1/admin/orders/held-payments", admin).body().get("items").toString()).contains(id);
        Response refunded = api.post("/api/v1/admin/orders/" + id + "/refund-held-payment",
                Map.of("reason", "Paid the wrong amount"), admin);
        assertThat(refunded.body().get("order").get("status").asString()).isEqualTo("CANCELLED");
        await().atMost(Duration.ofSeconds(10)).until(() -> "PROCESSED".equals(jdbc.sql(
                "SELECT refund_status FROM orders WHERE id = :id").param("id", UUID.fromString(id)).query(String.class).single()));
        assertThat(jdbc.sql("SELECT refund_amount FROM orders WHERE id = :id").param("id", UUID.fromString(id))
                .query(Long.class).single()).isEqualTo(10_000);
    }

    @Test
    void unpaidOrdersExpireAndALatePaymentRevivesThemIfStockAllows() {
        Seller seller = seller();
        String listing = liveListing(seller, 5_000, 1);
        Buyer buyer = buyer();
        String id = place(buyer, listing, 1).text("id");
        assertThat(api.get("/api/v1/listings/" + listing, null).text("status")).isEqualTo("SOLD_OUT");

        shift(id, "expires_at");
        sweeper.expireCheckouts();
        assertThat(status(id)).isEqualTo("EXPIRED");
        assertThat(api.get("/api/v1/listings/" + listing, null).text("status")).isEqualTo("ACTIVE");
        assertThat(api.post("/api/v1/orders/" + id + "/checkout", null, buyer.token()).code()).isEqualTo("NOT_AWAITING_PAYMENT");

        assertThat(pay(buyer, id).text("status")).isEqualTo("PAID");
        assertThat(api.get("/api/v1/listings/" + listing, null).text("status")).isEqualTo("SOLD_OUT");
    }

    @Test
    void aLatePaymentWithNoStockLeftIsRefundedInFullMinusPaystacksFee() {
        Seller seller = seller();
        String listing = liveListing(seller, 5_000, 1);
        Buyer late = buyer();
        String lateOrder = place(late, listing, 1).text("id");
        shift(lateOrder, "expires_at");
        sweeper.expireCheckouts();
        Buyer other = buyer();
        String otherOrder = place(other, listing, 1).text("id");
        pay(other, otherOrder);

        Response r = pay(late, lateOrder);
        assertThat(r.text("status")).isIn("REFUNDING", "REFUNDED");
        awaitStatus(lateOrder, "REFUNDED");
        Money total = Money.ofKobo(r.body().get("totalKobo").asLong());
        assertThat(order(lateOrder, late.token()).body().get("refund").get("amountKobo").asLong())
                .isEqualTo(total.minus(PaystackFees.collection(total)).kobo());
        // only the other buyer's price is in escrow
        assertThat(ledger.balance(Account.vendorPending(UUID.fromString(seller.vendorId())))).isEqualTo(Money.ofNaira(5_000));
    }

    @Test
    void cancellingBeforeAndAfterPaying() {
        Seller seller = seller();
        String listing = liveListing(seller, 5_000, 2);
        Buyer buyer = buyer();

        String unpaid = place(buyer, listing, 1).text("id");
        assertThat(api.post("/api/v1/orders/" + unpaid + "/cancel", Map.of("reason", "Changed my mind"), buyer.token())
                .text("status")).isEqualTo("CANCELLED");

        String paid = place(buyer, listing, 1).text("id");
        pay(buyer, paid);
        assertThat(api.post("/api/v1/orders/" + paid + "/cancel", null, buyer.token()).text("status")).isEqualTo("REFUNDING");
        awaitStatus(paid, "REFUNDED");
        Response view = order(paid, buyer.token());
        assertThat(view.body().get("refund").get("kind").asString()).isEqualTo("PRICE_ONLY");
        assertThat(view.body().get("refund").get("amountKobo").asLong()).isEqualTo(500_000);
        assertThat(ledger.balance(Account.vendorPending(UUID.fromString(seller.vendorId())))).isEqualTo(Money.ZERO);
        assertThat(api.get("/api/v1/listings/" + listing, null).body().get("stock").asInt()).isEqualTo(2);
    }

    @Test
    void sellerCancelRefundsThePrice() {
        Paid p = paidOrder(8_000);
        assertThat(api.post("/api/v1/vendor/orders/" + p.orderId() + "/cancel", Map.of("reason", "Out of stock"),
                p.seller().token()).text("status")).isEqualTo("REFUNDING");
        awaitStatus(p.orderId(), "REFUNDED");
        assertThat(ledger.balance(Account.vendorPending(p.vendor()))).isEqualTo(Money.ZERO);
    }

    @Test
    void missedShipDeadlineThenGraceThenAutomaticRefund() {
        Paid p = paidOrder(5_000);
        shift(p.orderId(), "ship_by");
        sweeper.markShipOverdue();
        assertThat(status(p.orderId())).isEqualTo("SHIP_OVERDUE");

        shift(p.orderId(), "grace_until");
        paystack.holdRefunds(true);
        try {
            sweeper.refundAfterGrace();
            assertThat(status(p.orderId())).isEqualTo("REFUNDING");
            await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("SELECT refund_id FROM orders WHERE id = :id")
                    .param("id", UUID.fromString(p.orderId())).query(String.class).optional().isPresent());
            // escrow stays until Paystack confirms
            assertThat(ledger.balance(Account.vendorPending(p.vendor()))).isEqualTo(Money.ofNaira(5_000));

            paystack.settleRefund(p.orderId(), RefundStatus.PROCESSED);
            jdbc.sql("UPDATE orders SET refund_requested_at = now() - interval '1 hour' WHERE id = :id")
                    .param("id", UUID.fromString(p.orderId())).update();
            sweeper.checkStuckRefunds();
        } finally {
            paystack.holdRefunds(false);
        }
        assertThat(status(p.orderId())).isEqualTo("REFUNDED");
        assertThat(order(p.orderId(), p.buyer().token()).body().get("refund").get("kind").asString())
                .isEqualTo("FULL_MINUS_PROVIDER_FEE");
        assertThat(ledger.balance(Account.vendorPending(p.vendor()))).isEqualTo(Money.ZERO);
    }

    @Test
    void shippingDuringGraceStillWorks() {
        Paid p = paidOrder(5_000);
        shift(p.orderId(), "ship_by");
        sweeper.markShipOverdue();
        assertThat(api.post("/api/v1/vendor/orders/" + p.orderId() + "/ship", null, p.seller().token()).text("status"))
                .isEqualTo("SHIPPED");
    }

    @Test
    void autoReleaseAfterTheConfirmationWindow() {
        Paid p = paidOrder(5_000);
        api.post("/api/v1/vendor/orders/" + p.orderId() + "/ship", null, p.seller().token());
        sweeper.autoRelease();
        assertThat(status(p.orderId())).isEqualTo("SHIPPED");
        shift(p.orderId(), "auto_release_at");
        sweeper.autoRelease();
        assertThat(status(p.orderId())).isEqualTo("COMPLETED");
        assertThat(ledger.balance(Account.vendorAvailable(p.vendor()))).isEqualTo(Money.ofNaira(5_000));
    }

    @Test
    void remindersGoOutOnce() {
        Paid p = paidOrder(5_000);
        jdbc.sql("UPDATE orders SET ship_by = now() + interval '2 hours' WHERE id = :id")
                .param("id", UUID.fromString(p.orderId())).update();
        sweeper.sendReminders();
        sweeper.sendReminders();
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE type = 'order.ship-reminder' AND payload->>'orderId' = :id")
                .param("id", p.orderId()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void newSellerLimits() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String pricey = liveListing(seller, 100_001, 1);
        assertThat(place(buyer, pricey, 1).code()).isEqualTo("NEW_SELLER_ORDER_LIMIT");

        String listing = liveListing(seller, 100_000, 5);
        assertThat(place(buyer, listing, 1).status()).isEqualTo(201);
        assertThat(place(buyer, listing, 1).status()).isEqualTo(201);
        assertThat(place(buyer, listing, 1).status()).isEqualTo(201);
        assertThat(place(buyer, listing, 1).code()).isEqualTo("NEW_SELLER_BUSY");
    }

    @Test
    void sellersCanBuyButNotFromThemselves() {
        Seller seller = seller();
        String own = liveListing(seller, 5_000, 1);
        Buyer asSeller = new Buyer(seller.email(), seller.token());
        assertThat(place(asSeller, own, 1).code()).isEqualTo("OWN_LISTING");
        assertThat(place(asSeller, liveListing(seller(), 5_000, 1), 1).status()).isEqualTo(201);
    }

    @Test
    void ordersArePrivate() {
        Paid p = paidOrder(5_000);
        assertThat(order(p.orderId(), buyer().token()).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/vendor/orders/" + p.orderId() + "/ship", null, seller().token()).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/orders/" + p.orderId() + "/confirm", null, p.seller().token()).status()).isEqualTo(404);
    }

    @Test
    void escrowInvariantHolds() {
        paidOrder(5_000);
        Long ordersInEscrow = jdbc.sql("""
                SELECT coalesce(sum(price), 0) FROM orders WHERE status IN ('PAID', 'SHIP_OVERDUE', 'SHIPPED', 'DISPUTED', 'REFUNDING')
                """).query(Long.class).single();
        Long ledgerPending = jdbc.sql("""
                SELECT coalesce(sum(b.balance), 0) FROM account_balances b JOIN ledger_accounts a ON a.id = b.account_id
                WHERE a.type = 'VENDOR_PENDING'
                """).query(Long.class).single();
        assertThat(ledgerPending).isEqualTo(ordersInEscrow);
    }

    // ---- webhook + admin helpers --------------------------------------------------------------------

    int webhook(String body, String signature) {
        return RestClient.create("http://localhost:" + port).post().uri("/api/v1/payments/paystack/webhook")
                .contentType(MediaType.APPLICATION_JSON).header("x-paystack-signature", signature).body(body)
                .retrieve().onStatus(s -> true, (q, r) -> {
                }).toBodilessEntity().getStatusCode().value();
    }

    static String sign(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec("sk_test_kova_integration_tests_only".getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }
}
