package com.kova.payments.application;

import com.kova.payments.api.PaymentEvents;
import com.kova.shared.id.UuidV7;
import com.kova.shared.outbox.Outbox;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Paystack webhooks: check the signature, store the raw event once, publish a small event for the
 * module that cares, answer 200. The work happens in the worker, which asks Paystack for the truth
 * (SYSTEM.md §12: never trust the webhook body alone).
 */
@Service
public class WebhookIntake {

    private static final Logger log = LoggerFactory.getLogger(WebhookIntake.class);

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final JsonMapper json;
    private final Clock clock;
    private final byte[] secret;

    WebhookIntake(JdbcClient jdbc, Outbox outbox, JsonMapper json, Clock clock,
                  @Value("${kova.payments.secret-key:}") String secretKey) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.json = json;
        this.clock = clock;
        this.secret = secretKey.getBytes(StandardCharsets.UTF_8);
    }

    public enum Outcome { ACCEPTED, DUPLICATE, IGNORED, BAD_SIGNATURE }

    /** HMAC-SHA512 of the raw body with the secret key, hex, compared in constant time. */
    public boolean signatureValid(byte[] body, @Nullable String signature) {
        if (secret.length == 0 || signature == null) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret, "HmacSHA512"));
            byte[] expected = HexFormat.of().formatHex(mac.doFinal(body)).getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(expected, signature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional
    public Outcome receive(byte[] body, @Nullable String signature) {
        if (!signatureValid(body, signature)) {
            log.warn("Paystack webhook with a bad signature rejected");
            return Outcome.BAD_SIGNATURE;
        }
        JsonNode root = json.readTree(body);
        String event = root.path("event").asString("");
        JsonNode data = root.path("data");
        String reference = switch (event) {
            case "refund.processed", "refund.failed", "refund.pending", "refund.processing" ->
                    text(data.path("transaction_reference"));
            default -> text(data.path("reference"));
        };
        String id = text(data.path("id"));
        String dedupKey = event + ":" + (id != null ? id + ":" + data.path("status").asString("") : sha256(body));

        int inserted = jdbc.sql("""
                        INSERT INTO payment_webhook_events (id, dedup_key, event, reference, payload, received_at)
                        VALUES (:id, :key, :event, :reference, CAST(:payload AS jsonb), :now)
                        ON CONFLICT (dedup_key) DO NOTHING
                        """)
                .param("id", UuidV7.generate(clock))
                .param("key", dedupKey)
                .param("event", event)
                .param("reference", reference)
                .param("payload", new String(body, StandardCharsets.UTF_8))
                .param("now", java.sql.Timestamp.from(clock.instant()))
                .update();
        if (inserted == 0) {
            log.info("Paystack webhook {} for {} already received", event, reference);
            return Outcome.DUPLICATE;
        }
        String type = switch (event) {
            case "charge.success" -> PaymentEvents.CHARGE_SUCCEEDED;
            case "transfer.success", "transfer.failed", "transfer.reversed" -> PaymentEvents.TRANSFER_UPDATED;
            case "refund.processed", "refund.failed" -> PaymentEvents.REFUND_UPDATED;
            default -> null;
        };
        if (type == null || reference == null) {
            log.info("Paystack webhook {} stored, nothing to do", event);
            return Outcome.IGNORED;
        }
        outbox.publish(type, Map.of("reference", reference));
        log.info("Paystack webhook {} for {} accepted", event, reference);
        return Outcome.ACCEPTED;
    }

    private static @Nullable String text(JsonNode node) {
        return node.isMissingNode() || node.isNull() || node.asString("").isBlank() ? null : node.asString();
    }

    private static String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
