package com.kova.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.ledger.api.Account;
import com.kova.ledger.api.Ledger;
import com.kova.notifications.application.Receipts;
import com.kova.orders.application.OrderSweeper;
import com.kova.payments.api.PaystackFees;
import com.kova.shared.money.Money;
import com.kova.support.Api.Response;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** Cart → one payment → one order per seller, each with its own escrow and refunds. */
class CartIT extends IntegrationTest {

    @Autowired
    Ledger ledger;

    @Autowired
    OrderSweeper sweeper;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    Receipts receipts;

    // ---- helpers ------------------------------------------------------------------------------------

    Response add(Buyer buyer, String listing, int quantity) {
        return api.put("/api/v1/cart/items/" + listing, Map.of("quantity", quantity), buyer.token());
    }

    Response cart(Buyer buyer) {
        return api.get("/api/v1/cart", buyer.token());
    }

    Response checkout(Buyer buyer, long totalKobo) {
        return api.post("/api/v1/cart/checkout", Map.of("delivery", ADDRESS, "totalKobo", totalKobo), buyer.token());
    }

    String listing(Seller seller, String title, long priceNaira, int stock) {
        Map<String, Object> body = new HashMap<>(listingBody(priceNaira, stock));
        body.put("title", title);
        return liveListing(seller, body);
    }

    int stock(String listing) {
        return jdbc.sql("SELECT stock FROM listings WHERE id = :id").param("id", UUID.fromString(listing)).query(Integer.class).single();
    }

    Response order(String id, Buyer buyer) {
        return api.get("/api/v1/orders/" + id, buyer.token());
    }

    void awaitStatus(String order, Buyer buyer, String status) {
        await().atMost(Duration.ofSeconds(10)).until(() -> order(order, buyer).text("status").equals(status));
    }

    Money pending(Seller s) {
        return ledger.balance(Account.vendorPending(UUID.fromString(s.vendorId())));
    }

    /** Two sellers: ada (jacket ×2, bag) and ben (phone). */
    record Placed(Seller ada, Seller ben, Buyer buyer, String jacket, String bag, String phone, Response checkout) {

        String id() {
            return checkout.text("id");
        }

        String orderOf(Seller s) {
            for (JsonNode o : checkout.body().get("orders")) {
                if (o.get("vendorId").asString().equals(s.vendorId())) {
                    return o.get("id").asString();
                }
            }
            throw new AssertionError("no order for " + s);
        }
    }

    Placed placed() {
        Seller ada = seller();
        Seller ben = seller();
        Buyer buyer = buyer();
        String jacket = listing(ada, "Denim jacket", 4_000, 5);
        String bag = listing(ada, "Leather bag", 7_000, 1);
        String phone = listing(ben, "Used phone", 30_000, 1);
        add(buyer, jacket, 2);
        add(buyer, phone, 1);
        Response cart = add(buyer, bag, 1);
        assertThat(cart.body().get("ready").asBoolean()).isTrue();
        Response checkout = checkout(buyer, cart.body().get("totalKobo").asLong());
        assertThat(checkout.status()).isEqualTo(201);
        return new Placed(ada, ben, buyer, jacket, bag, phone, checkout);
    }

    Placed paid() {
        Placed p = placed();
        paystack.pay(p.id());
        Response done = api.post("/api/v1/checkouts/" + p.id() + "/verify-payment", null, p.buyer().token());
        done.body().get("orders").forEach(o -> assertThat(o.get("status").asString()).isEqualTo("PAID"));
        return p;
    }

    // ---- tests --------------------------------------------------------------------------------------

    @Test
    void cartIsGroupedBySellerWithTheFeeOfEachSellersPart() {
        Seller ada = seller();
        Seller ben = seller();
        Buyer buyer = buyer();
        String jacket = listing(ada, "Denim jacket", 4_000, 5);
        add(buyer, jacket, 1);
        add(buyer, listing(ben, "Used phone", 30_000, 1), 1);
        add(buyer, listing(ada, "Leather bag", 7_000, 1), 1);
        JsonNode cart = add(buyer, jacket, 2).body(); // changes the quantity, not a second line

        assertThat(cart.get("units").asInt()).isEqualTo(4);
        JsonNode first = cart.get("sellers").get(0);
        assertThat(first.get("vendorId").asString()).isEqualTo(ada.vendorId());
        assertThat(first.get("items")).hasSize(2);
        // 15,000: 5% of 10,000 + 3.5% of 5,000 = 675, + 100. 30,000: 500 + 700 = 1,200, + 100.
        assertThat(first.get("priceKobo").asLong()).isEqualTo(1_500_000);
        assertThat(first.get("serviceFeeKobo").asLong()).isEqualTo(77_500);
        assertThat(cart.get("sellers").get(1).get("serviceFeeKobo").asLong()).isEqualTo(130_000);
        assertThat(cart.get("totalKobo").asLong()).isEqualTo(4_500_000 + 77_500 + 130_000);

        assertThat(api.delete("/api/v1/cart/items/" + jacket, buyer.token()).body().get("units").asInt()).isEqualTo(2);
        assertThat(cart(buyer()).body().get("sellers")).isEmpty();
    }

    @Test
    void onePaymentMakesOneOrderPerSeller() {
        Placed p = paid();
        assertThat(p.checkout().text("checkoutUrl")).contains(p.id());
        assertThat(p.checkout().body().get("orders")).hasSize(2);
        assertThat(cart(p.buyer()).body().get("sellers")).isEmpty();
        assertThat(stock(p.jacket())).isEqualTo(3);
        assertThat(pending(p.ada())).isEqualTo(Money.ofNaira(15_000));
        assertThat(pending(p.ben())).isEqualTo(Money.ofNaira(30_000));

        JsonNode adas = order(p.orderOf(p.ada()), p.buyer()).body();
        assertThat(adas.get("title").asString()).isEqualTo("Denim jacket + 1 more");
        assertThat(adas.get("quantity").asInt()).isEqualTo(1);
        assertThat(adas.get("items")).hasSize(2);
        assertThat(adas.get("items").get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(adas.get("sharedCheckout").get("orders").asInt()).isEqualTo(2);

        // The seller sees their own items and nothing of the shared payment.
        JsonNode seen = api.get("/api/v1/orders/" + p.orderOf(p.ada()), p.ada().token()).body();
        assertThat(seen.get("sharedCheckout").isNull()).isTrue();
        assertThat(api.get("/api/v1/orders/" + p.orderOf(p.ben()), p.ada().token()).status()).isEqualTo(404);
        assertThat(api.get("/api/v1/vendor/orders?q=leather", p.ada().token()).body().get("items")).hasSize(1);

        // Paystack's one fee is split over the orders, to the kobo.
        long total = p.checkout().body().get("totalKobo").asLong();
        assertThat(jdbc.sql("SELECT sum(paystack_fee) FROM orders WHERE checkout_id = :id").param("id", UUID.fromString(p.id()))
                .query(Long.class).single()).isEqualTo(PaystackFees.collection(Money.ofKobo(total)).kobo());
        assertThat(ledger.invariantProblems()).isEmpty();
    }

    @Test
    void theReceiptListsEveryItem() throws Exception {
        Placed p = paid();
        UUID buyer = UUID.fromString(api.get("/api/v1/me", p.buyer().token()).text("id"));
        PdfReader pdf = new PdfReader(receipts.forOrder(UUID.fromString(p.orderOf(p.ada())), buyer).bytes());
        assertThat(new PdfTextExtractor(pdf).getTextFromPage(1)).contains("Denim jacket").contains("Leather bag")
                .contains("NGN 8,000.00").contains("NGN 15,775.00").doesNotContain("Used phone");
    }

    @Test
    void eachOrderIsRefundedOnItsOwn() {
        Placed p = paid();
        api.post("/api/v1/orders/" + p.orderOf(p.ada()) + "/cancel", null, p.buyer().token());
        awaitStatus(p.orderOf(p.ada()), p.buyer(), "REFUNDED");
        assertThat(order(p.orderOf(p.ben()), p.buyer()).text("status")).isEqualTo("PAID");
        assertThat(paystack.refunded(p.id())).isEqualTo(Money.ofNaira(15_000));
        assertThat(stock(p.jacket())).isEqualTo(5);
        assertThat(stock(p.bag())).isEqualTo(1);
        assertThat(pending(p.ada())).isEqualTo(Money.ZERO);
        assertThat(pending(p.ben())).isEqualTo(Money.ofNaira(30_000));

        api.post("/api/v1/orders/" + p.orderOf(p.ben()) + "/cancel", null, p.buyer().token());
        awaitStatus(p.orderOf(p.ben()), p.buyer(), "REFUNDED");
        assertThat(paystack.refunded(p.id())).isEqualTo(Money.ofNaira(45_000));
        assertThat(ledger.invariantProblems()).isEmpty();
    }

    @Test
    void theWebhookPaysEveryOrderAndRepeatsAreHarmless() {
        Placed p = placed();
        paystack.pay(p.id());
        String body = "{\"event\":\"charge.success\",\"data\":{\"id\":" + System.nanoTime() + ",\"reference\":\"" + p.id() + "\"}}";
        assertThat(webhook(body)).isEqualTo(200);
        awaitStatus(p.orderOf(p.ada()), p.buyer(), "PAID");
        awaitStatus(p.orderOf(p.ben()), p.buyer(), "PAID");
        api.post("/api/v1/checkouts/" + p.id() + "/verify-payment", null, p.buyer().token());
        api.post("/api/v1/orders/" + p.orderOf(p.ben()) + "/verify-payment", null, p.buyer().token());
        assertThat(pending(p.ben())).isEqualTo(Money.ofNaira(30_000));
    }

    @Test
    void cancellingBeforePayingCancelsTheWholeCheckout() {
        Placed p = placed();
        assertThat(api.post("/api/v1/orders/" + p.orderOf(p.ben()) + "/cancel", null, p.buyer().token()).text("status")).isEqualTo("CANCELLED");
        assertThat(order(p.orderOf(p.ada()), p.buyer()).text("status")).isEqualTo("CANCELLED");
        assertThat(List.of(stock(p.jacket()), stock(p.bag()), stock(p.phone()))).containsExactly(5, 1, 1);
    }

    @Test
    void latePaymentKeepsWhatIsStillThereAndRefundsTheRest() {
        Placed p = placed();
        jdbc.sql("UPDATE orders SET expires_at = now() - interval '1 minute' WHERE checkout_id = :id")
                .param("id", UUID.fromString(p.id())).update();
        sweeper.expireCheckouts();
        assertThat(order(p.orderOf(p.ada()), p.buyer()).text("status")).isEqualTo("EXPIRED");
        // Someone else buys the bag, so ada's order can't be filled any more; ben's can.
        api.post("/api/v1/orders", Map.of("listingId", p.bag(), "quantity", 1, "delivery", ADDRESS), buyer().token());
        paystack.pay(p.id());
        api.post("/api/v1/checkouts/" + p.id() + "/verify-payment", null, p.buyer().token());

        assertThat(order(p.orderOf(p.ben()), p.buyer()).text("status")).isEqualTo("PAID");
        awaitStatus(p.orderOf(p.ada()), p.buyer(), "REFUNDED");
        assertThat(stock(p.jacket())).isEqualTo(5); // the jackets taken for a moment went back
        JsonNode adas = order(p.orderOf(p.ada()), p.buyer()).body();
        assertThat(adas.get("refund").get("kind").asString()).isEqualTo("FULL_MINUS_PROVIDER_FEE");
        assertThat(adas.get("refund").get("amountKobo").asLong()).isLessThan(adas.get("totalKobo").asLong())
                .isGreaterThan(adas.get("priceKobo").asLong());
        assertThat(ledger.invariantProblems()).isEmpty();
    }

    @Test
    void aWrongAmountHoldsEveryOrderAndOneDecisionRefundsItAll() {
        Placed p = placed();
        paystack.pay(p.id(), Money.ofKobo(1_000_001));
        JsonNode held = api.post("/api/v1/checkouts/" + p.id() + "/verify-payment", null, p.buyer().token()).body();
        held.get("orders").forEach(o -> assertThat(o.get("paymentHeld").asBoolean()).isTrue());
        assertThat(pending(p.ada())).isEqualTo(Money.ZERO);

        String admin = adminToken();
        assertThat(api.post("/api/v1/admin/orders/" + p.orderOf(p.ada()) + "/refund-held-payment", Map.of("reason", "Wrong amount"), admin).status()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(10)).until(() -> paystack.refunded(p.id()).kobo() == 1_000_001);
        assertThat(order(p.orderOf(p.ben()), p.buyer()).text("status")).isEqualTo("CANCELLED");
        assertThat(stock(p.phone())).isEqualTo(1);
    }

    @Test
    void nothingIsPlacedWhenTheCartChanged() {
        Seller ada = seller();
        Seller ben = seller();
        Buyer buyer = buyer();
        String jacket = listing(ada, "Denim jacket", 4_000, 5);
        String phone = listing(ben, "Used phone", 30_000, 1);
        add(buyer, jacket, 1);
        long total = add(buyer, phone, 1).body().get("totalKobo").asLong();
        assertThat(checkout(buyer, total - 1).code()).isEqualTo("CART_CHANGED");

        api.post("/api/v1/orders", Map.of("listingId", phone, "quantity", 1, "delivery", ADDRESS), buyer().token());
        JsonNode cart = cart(buyer).body();
        assertThat(cart.get("ready").asBoolean()).isFalse();
        assertThat(cart.get("sellers").get(1).get("items").get(0).get("available").asInt()).isZero();
        assertThat(cart.get("totalKobo").asLong()).isLessThan(total); // the sold-out phone isn't counted
        assertThat(checkout(buyer, cart.get("totalKobo").asLong()).code()).isEqualTo("CART_CHANGED");
        assertThat(stock(jacket)).isEqualTo(5);

        api.delete("/api/v1/cart/items/" + phone, buyer.token());
        Response one = checkout(buyer, cart(buyer).body().get("totalKobo").asLong());
        // A single seller: the same as buy now, the order is its own payment.
        assertThat(one.text("id")).isEqualTo(one.body().get("orders").get(0).get("id").asString());
        assertThat(checkout(buyer, 1).code()).isEqualTo("CART_EMPTY");
    }

    @Test
    void whatCannotGoInTheCart() {
        Seller ada = seller();
        Buyer buyer = buyer();
        String jacket = listing(ada, "Denim jacket", 4_000, 2);
        assertThat(add(new Buyer(ada.email(), ada.token()), jacket, 1).code()).isEqualTo("OWN_LISTING");
        assertThat(add(buyer, jacket, 3).code()).isEqualTo("OUT_OF_STOCK");
        assertThat(add(buyer, UUID.randomUUID().toString(), 1).status()).isEqualTo(404);
        assertThat(add(buyer, jacket, 0).status()).isEqualTo(400);
        assertThat(api.get("/api/v1/cart", null).status()).isEqualTo(401);

        // New sellers: ₦100,000 an order, counted over everything from them.
        add(buyer, listing(ada, "Camera", 60_000, 1), 1);
        JsonNode cart = add(buyer, listing(ada, "Lens", 50_000, 1), 1).body();
        assertThat(cart.get("sellers").get(0).get("problem").asString()).contains("new seller");
        assertThat(cart.get("ready").asBoolean()).isFalse();
    }

    @Test
    void twoCheckoutsAtOncePlaceTheCartOnce() throws Exception {
        Buyer buyer = buyer();
        String jacket = listing(seller(), "Denim jacket", 4_000, 5);
        long total = add(buyer, jacket, 1).body().get("totalKobo").asLong();
        try (var pool = Executors.newFixedThreadPool(4)) {
            Callable<Integer> go = () -> checkout(buyer, total).status();
            List<Integer> answers = pool.invokeAll(List.of(go, go, go, go)).stream().map(f -> f.resultNow()).toList();
            assertThat(answers).containsOnlyOnce(201).contains(409);
        }
        assertThat(stock(jacket)).isEqualTo(4);
    }

    @Test
    void aCheckoutBelongsToItsBuyer() {
        Placed p = placed();
        String other = buyer().token();
        assertThat(api.get("/api/v1/checkouts/" + p.id(), other).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/checkouts/" + p.id() + "/pay", null, other).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/checkouts/" + p.id() + "/pay", null, p.buyer().token()).text("checkoutUrl")).contains(p.id());
    }
}
