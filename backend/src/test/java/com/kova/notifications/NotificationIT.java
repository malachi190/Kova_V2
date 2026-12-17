package com.kova.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

class NotificationIT extends IntegrationTest {

    JsonNode bell(String token) {
        return api.get("/api/v1/notifications", token).body();
    }

    @Test
    void paymentNotifiesBuyerAndSellerInTheBellAndByEmail() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 18_500);

        await().atMost(Duration.ofSeconds(10)).until(() -> bell(buyer.token()).get("unread").asLong() >= 1);
        JsonNode item = bell(buyer.token()).get("items").get(0);
        assertThat(item.get("title").asString()).isEqualTo("Payment received: your money is safe");
        assertThat(item.get("link").asString()).isEqualTo("/orders/" + order);
        await().atMost(Duration.ofSeconds(10)).until(() -> bell(seller.token()).get("unread").asLong() >= 1);
        assertThat(bell(seller.token()).toString()).contains("New order: Vintage bomber jacket");

        String html = mailpit.latestHtml(buyer.email(), "Payment received");
        assertThat(html).contains("Vintage bomber jacket").contains("₦19,398.00").contains("Download receipt (PDF)")
                .contains("/orders/" + order + "/receipt").doesNotContain("[[$").doesNotContain("${").doesNotContain(" th:");
        String sellerHtml = mailpit.latestHtml(seller.email(), "New order");
        assertThat(sellerHtml).contains("Ship this order").doesNotContain("Download receipt");

        assertThat(api.post("/api/v1/notifications/read", null, buyer.token()).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/notifications/unread-count", buyer.token()).body().get("unread").asLong()).isZero();
    }

    @Test
    void receiptPdfForBuyerAndSellerOnly() {
        Seller seller = seller();
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, 25_000);

        var pdf = RestClient.create("http://localhost:" + port).get().uri("/api/v1/orders/" + order + "/receipt")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyer.token()).retrieve().toEntity(byte[].class);
        assertThat(pdf.getHeaders().getContentType().toString()).isEqualTo("application/pdf");
        assertThat(new String(pdf.getBody(), 0, 5)).isEqualTo("%PDF-");
        assertThat(pdf.getBody().length).isGreaterThan(2_000);

        assertThat(receiptStatus(order, seller.token())).isEqualTo(200);
        assertThat(receiptStatus(order, buyer().token())).isEqualTo(404);

        String unpaid = api.post("/api/v1/orders", Map.of("listingId", liveListing(seller, 1_000, 1), "quantity", 1,
                "delivery", ADDRESS), buyer.token()).text("id");
        assertThat(receiptStatus(unpaid, buyer.token())).isEqualTo(409);
    }

    int receiptStatus(String order, String token) {
        return RestClient.create("http://localhost:" + port).get().uri("/api/v1/orders/" + order + "/receipt")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).retrieve().onStatus(s -> true, (q, r) -> {
                }).toBodilessEntity().getStatusCode().value();
    }
}
