package com.kova.orders.application;

import com.kova.orders.domain.Order;
import com.kova.shared.crypto.FieldEncryptor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The buyer's 6-digit delivery code (encrypted at rest, bound to its order) and rider link tokens
 * (random, only their SHA-256 hash is stored, like a password reset token).
 */
@Component
public class DeliveryCodes {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final FieldEncryptor encryptor;

    DeliveryCodes(FieldEncryptor encryptor) {
        this.encryptor = encryptor;
    }

    /** Gives the order a code if it has none (orders paid before codes existed get one when they ship). */
    public void ensureCode(Order o) {
        if (o.deliveryCodeEncrypted() == null) {
            String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
            o.deliveryCodeIssued(encryptor.encrypt(context(o), code));
        }
    }

    public @Nullable String code(Order o) {
        return o.deliveryCodeEncrypted() == null ? null : encryptor.decrypt(context(o), o.deliveryCodeEncrypted());
    }

    /** Compares in constant time, so response timing doesn't leak how many digits were right. */
    public boolean matches(Order o, String entered) {
        String code = code(o);
        String clean = entered == null ? "" : entered.replaceAll("\\s", "");
        return code != null && MessageDigest.isEqual(code.getBytes(StandardCharsets.UTF_8), clean.getBytes(StandardCharsets.UTF_8));
    }

    /** A new rider link token (43 url-safe characters, 256 bits). */
    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String context(Order o) {
        return "orders.delivery-code:" + o.id();
    }
}
