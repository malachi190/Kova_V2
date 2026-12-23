package com.kova.payments.infrastructure;

import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PaymentProviderException;
import com.kova.payments.api.PayoutGateway;
import com.kova.shared.money.Money;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Paystack REST API (https://paystack.com/docs/api). Amounts are kobo both ways.
 * Failures to reach Paystack or 5xx answers become {@link PaymentProviderException}: the caller
 * (a queue consumer or a job) retries. No automatic retries here, so a non-idempotent call is never
 * sent twice by accident.
 */
public class PaystackClient implements PaymentGateway, PayoutGateway {

    static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    static final List<String> CHANNELS = List.of("bank_transfer", "card", "ussd");

    private static final Logger log = LoggerFactory.getLogger(PaystackClient.class);

    private final RestClient http;
    private final JsonMapper json;

    public PaystackClient(String baseUrl, String secretKey, JsonMapper json) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.http = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + secretKey)
                .build();
        this.json = json;
    }

    record Answer(int status, JsonNode body) {
        boolean ok() {
            return status / 100 == 2 && body.path("status").asBoolean(false);
        }

        JsonNode data() {
            return body.path("data");
        }

        String message() {
            return body.path("message").asString("");
        }
    }

    // ---- Payments -----------------------------------------------------------------------------------

    @Override
    public Checkout initialize(String reference, Money amount, String email, String callbackUrl) {
        Answer a = send("POST", "/transaction/initialize", Map.of("email", email, "amount", amount.kobo(),
                "reference", reference, "callback_url", callbackUrl, "channels", CHANNELS,
                "metadata", Map.of("reference", reference)));
        if (!a.ok()) {
            throw new PaymentProviderException("Paystack initialize " + reference + " failed: " + a.message());
        }
        return new Checkout(reference, a.data().path("authorization_url").asString());
    }

    @Override
    public Charge verify(String reference) {
        Answer a = send("GET", "/transaction/verify/" + reference, null);
        if (a.status() == 400 || a.status() == 404) {
            return Charge.notFound(reference);
        }
        if (!a.ok()) {
            throw new PaymentProviderException("Paystack verify " + reference + " failed: " + a.message());
        }
        JsonNode d = a.data();
        ChargeStatus status = switch (d.path("status").asString("")) {
            case "success" -> ChargeStatus.SUCCESS;
            case "failed", "reversed" -> ChargeStatus.FAILED;
            default -> ChargeStatus.PENDING; // abandoned, ongoing, pending, processing, queued
        };
        if (!"NGN".equals(d.path("currency").asString("NGN"))) {
            status = ChargeStatus.FAILED;
        }
        return new Charge(reference, status, Money.ofKobo(d.path("amount").asLong()), Money.ofKobo(d.path("fees").asLong(0)),
                instant(d.path("paid_at")), text(d.path("channel")), text(d.path("id")));
    }

    /**
     * Paystack has no idempotency key for refunds, but it keeps our note and lists the refunds of a payment.
     * The note starts with the order number, so a refund already made for this order is found and reused.
     * (Checked in test mode, 2026-12-23: one payment takes several part refunds, up to its amount.)
     */
    @Override
    public Refund refund(String reference, String orderRef, Money amount, String reason) {
        String mark = "Kova order " + orderRef + ":";
        Charge charge = verify(reference);
        if (charge.providerId() != null) {
            Answer existing = send("GET", "/refund?perPage=100&transaction=" + charge.providerId(), null);
            if (!existing.ok()) {
                throw new PaymentProviderException("Paystack refund list for " + reference + " failed: " + existing.message());
            }
            for (JsonNode r : existing.data()) {
                RefundStatus status = parseRefund(r.path("status").asString(""));
                if (r.path("merchant_note").asString("").startsWith(mark) && status != RefundStatus.FAILED) {
                    return new Refund(r.path("id").asString(), status);
                }
            }
        }
        Answer a = send("POST", "/refund", Map.of("transaction", reference, "amount", amount.kobo(),
                "merchant_note", mark + " " + reason));
        if (!a.ok()) {
            throw new PaymentProviderException("Paystack refund " + reference + " failed: " + a.message());
        }
        JsonNode d = a.data();
        return new Refund(d.path("id").asString(), parseRefund(d.path("status").asString("")));
    }

    @Override
    public Refund refundStatus(String refundId) {
        Answer a = send("GET", "/refund/" + refundId, null);
        if (!a.ok()) {
            throw new PaymentProviderException("Paystack refund status " + refundId + " failed: " + a.message());
        }
        return new Refund(refundId, parseRefund(a.data().path("status").asString("")));
    }

    static RefundStatus parseRefund(String s) {
        return switch (s) {
            case "processed" -> RefundStatus.PROCESSED;
            case "failed" -> RefundStatus.FAILED;
            default -> RefundStatus.PENDING; // pending, processing, needs-attention
        };
    }

    @Override
    public Money totalCollected(LocalDate day) {
        Answer a = send("GET", "/transaction/totals?from=" + day + "&to=" + day, null);
        if (!a.ok()) {
            throw new PaymentProviderException("Paystack totals failed: " + a.message());
        }
        return Money.ofKobo(a.data().path("total_volume").asLong());
    }

    // ---- Payouts ------------------------------------------------------------------------------------

    @Override
    public TransferStatus transfer(String reference, Money amount, String recipientCode, String reason) {
        Answer a = send("POST", "/transfer", Map.of("source", "balance", "amount", amount.kobo(),
                "recipient", recipientCode, "reference", reference, "reason", reason));
        if (a.ok()) {
            return transferStatus(a.data().path("status").asString(""));
        }
        if (a.status() / 100 == 4 && a.message().toLowerCase().contains("duplicate")) {
            return status(reference); // already sent: report the first transfer
        }
        if (a.status() / 100 == 4) {
            log.warn("Paystack refused transfer {}: {}", reference, a.message());
            return TransferStatus.FAILED;
        }
        throw new PaymentProviderException("Paystack transfer " + reference + " failed: " + a.message());
    }

    @Override
    public TransferStatus status(String reference) {
        Answer a = send("GET", "/transfer/verify/" + reference, null);
        if (a.status() == 400 || a.status() == 404) {
            return TransferStatus.NOT_FOUND;
        }
        if (!a.ok()) {
            throw new PaymentProviderException("Paystack transfer status " + reference + " failed: " + a.message());
        }
        return transferStatus(a.data().path("status").asString(""));
    }

    static TransferStatus transferStatus(String s) {
        return switch (s) {
            case "success" -> TransferStatus.SUCCESS;
            case "failed", "abandoned", "rejected", "blocked" -> TransferStatus.FAILED;
            case "reversed" -> TransferStatus.REVERSED;
            default -> TransferStatus.PENDING; // pending, processing, received, queued, otp
        };
    }

    @Override
    public String name() {
        return "paystack";
    }

    // ---- HTTP ---------------------------------------------------------------------------------------

    private Answer send(String method, String path, @Nullable Object body) {
        try {
            var spec = http.method(org.springframework.http.HttpMethod.valueOf(method)).uri(path);
            if (body != null) {
                spec.contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body));
            }
            return spec.exchange((req, res) -> {
                HttpStatusCode status = res.getStatusCode();
                byte[] bytes = res.getBody().readAllBytes();
                JsonNode node = bytes.length == 0 ? json.createObjectNode() : json.readTree(bytes);
                if (status.is5xxServerError()) {
                    throw new PaymentProviderException("Paystack " + method + " " + path + " → " + status.value());
                }
                return new Answer(status.value(), node);
            });
        } catch (ResourceAccessException e) {
            throw new PaymentProviderException("Paystack unreachable: " + e.getMessage(), e);
        } catch (tools.jackson.core.JacksonException e) {
            throw new PaymentProviderException("Paystack sent unreadable JSON for " + path, e);
        }
    }

    private static @Nullable String text(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? null : node.asString();
    }

    private static @Nullable Instant instant(JsonNode node) {
        String s = text(node);
        return s == null || s.isBlank() ? null : Instant.parse(s);
    }

}
