package com.kova;

import com.kova.shared.messaging.ProbeConsumerConfig;
import com.kova.identity.application.AdminProvisioning;
import com.kova.identity.domain.Totp;
import com.kova.payments.infrastructure.SimulatedPaymentGateway;
import com.kova.support.Api;
import com.kova.support.FlakyEmailConfig;
import com.kova.support.MailpitClient;
import java.time.Duration;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;
import javax.crypto.spec.SecretKeySpec;
import javax.crypto.Mac;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for integration tests: full app (both roles) against Testcontainers.
 * Subclasses share one Spring context and one set of containers thanks to context caching,
 * as long as they don't add their own configuration.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, ProbeConsumerConfig.class, FlakyEmailConfig.class})
@ActiveProfiles({"api", "worker", "test"})
public abstract class IntegrationTest {

    @Value("${local.server.port}")
    protected int port;

    @Value("${kova.test.mailpit-url}")
    private String mailpitUrl;

    protected Api api;
    protected MailpitClient mailpit;

    @BeforeEach
    void setUpClients() {
        api = new Api(port);
        mailpit = new MailpitClient(mailpitUrl);
    }

    /** A fresh address per test, so tests never see each other's codes. */
    protected static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 12) + "@test.kova.local";
    }

    public record Buyer(String email, String token) {
    }

    public record Seller(String email, String token, String vendorId) {
    }

    /** A signed-in buyer (passwordless). */
    protected Buyer buyer() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        String token = api.post("/api/v1/auth/buyer/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email))).text("accessToken");
        return new Buyer(email, token);
    }

    /** A seller who can publish and get paid: store, verified BVN (simulator), verified payout account. */
    protected Seller seller() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/vendor/signup", Map.of("email", email, "phone", uniquePhone(), "password", "correct horse battery"));
        String token = api.post("/api/v1/auth/vendor/signup/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email))).text("accessToken");
        api.post("/api/v1/vendor/profile", Map.of("storeName", "Store " + UUID.randomUUID().toString().substring(0, 8),
                "firstName", "Ada", "lastName", "Obi"), token);
        api.post("/api/v1/vendor/kyc", Map.of("bvn", "22212345671", "dateOfBirth", "1990-05-17"), token);
        Awaitility.await().atMost(Duration.ofSeconds(10)).until(() -> api.get("/api/v1/vendor/profile", token)
                .body().get("kyc").get("status").asString().equals("VERIFIED"));
        String vendorId = api.post("/api/v1/vendor/bank-account", Map.of("bankCode", "058", "accountNumber", "0123456781"), token)
                .text("id");
        return new Seller(email, token, vendorId);
    }

    protected static Map<String, Object> listingBody(long priceNaira, int stock) {
        return Map.of("title", "Vintage bomber jacket", "description", "Barely worn. Size M.", "priceKobo", priceNaira * 100,
                "stock", stock, "deliveryDays", 3, "condition", "LIKE_NEW", "city", "Ikeja", "state", "Lagos");
    }

    /** A live listing with one photo; returns its id. */
    protected String liveListing(Seller seller, long priceNaira, int stock) {
        return liveListing(seller, listingBody(priceNaira, stock));
    }

    /** A live listing from a custom body (see {@link #listingBody}). */
    protected String liveListing(Seller seller, Map<String, Object> body) {
        String id = api.post("/api/v1/vendor/listings", body, seller.token()).text("id");
        String key = api.post("/api/v1/vendor/listings/" + id + "/photos/uploads",
                Map.of("contentType", "image/jpeg", "size", 120_000), seller.token()).text("key");
        api.post("/api/v1/vendor/listings/" + id + "/photos", Map.of("key", key), seller.token());
        Api.Response live = api.post("/api/v1/vendor/listings/" + id + "/publish", null, seller.token());
        if (live.status() != 200) {
            throw new IllegalStateException("Could not publish: " + live.body());
        }
        return id;
    }

    @Autowired
    private AdminProvisioning adminProvisioning;

    /** A signed-in admin (password + TOTP). */
    protected String adminToken() {
        AdminProvisioning.AdminCredentials admin = adminProvisioning.createAdmin(uniqueEmail());
        String code = Totp.codeAt(admin.totpSecret(), Totp.stepAt(Instant.now()));
        return api.post("/api/v1/auth/admin/login", Map.of("email", admin.email(), "password", admin.password(),
                "totpCode", code)).text("accessToken");
    }

    @Autowired
    protected SimulatedPaymentGateway paystack;

    protected static final Map<String, Object> ADDRESS = Map.of("name", "Tunde Bakare", "phone", "+2348012345678",
            "address", "12 Allen Avenue", "city", "Ikeja", "state", "Lagos");

    /** A buyer buys one item from the seller and pays (simulated Paystack). Returns the order id. */
    protected String paidOrder(Seller seller, Buyer buyer, long priceNaira) {
        String listing = liveListing(seller, priceNaira, 1);
        String order = api.post("/api/v1/orders", Map.of("listingId", listing, "quantity", 1, "delivery", ADDRESS),
                buyer.token()).text("id");
        paystack.pay(order);
        api.post("/api/v1/orders/" + order + "/verify-payment", null, buyer.token());
        return order;
    }

    /** A sale shipped and confirmed: the price is in the seller's Available balance. Returns the order id. */
    protected String completedSale(Seller seller, long priceNaira) {
        Buyer buyer = buyer();
        String order = paidOrder(seller, buyer, priceNaira);
        api.post("/api/v1/vendor/orders/" + order + "/ship", null, seller.token());
        api.post("/api/v1/orders/" + order + "/confirm", null, buyer.token());
        return order;
    }

    /** Posts a Paystack webhook with the given signature; returns the HTTP status. */
    protected int webhook(String body, String signature) {
        return RestClient.create("http://localhost:" + port).post().uri("/api/v1/payments/paystack/webhook")
                .contentType(MediaType.APPLICATION_JSON).header("x-paystack-signature", signature).body(body)
                .retrieve().onStatus(st -> true, (q, r) -> {
                }).toBodilessEntity().getStatusCode().value();
    }

    /** Posts a correctly signed Paystack webhook (test secret key). */
    protected int webhook(String body) {
        return webhook(body, sign(body));
    }

    protected static String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec("sk_test_kova_integration_tests_only".getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A fresh valid Nigerian mobile number (+23480 + 8 random digits). */
    protected static String uniquePhone() {
        return "+23480" + String.format("%08d", (long) (Math.random() * 100_000_000L));
    }
}
