package com.kova.shared.crypto;

import com.kova.shared.security.SecurityProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Hashes short-lived secrets we only ever compare (OTP codes, refresh tokens) with HMAC-SHA256 and a
 * server-side key. A plain SHA-256 of a 6-digit code could be reversed by trying all 1,000,000 codes;
 * without the key, a leaked hash is useless. Passwords use Argon2id instead (slow on purpose).
 */
@Component
public class SecretHasher {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    public SecretHasher(SecurityProperties properties) {
        this.key = new SecretKeySpec(Keys.decode("kova.security.hashing-key", properties.hashingKey()), "HmacSHA256");
    }

    /** Hex HMAC of the parts joined with '|', e.g. {@code hash("otp", "BUYER_LOGIN", email, code)}. */
    public String hash(String... parts) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(String.join("|", parts).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC failed", e);
        }
    }

    /** Constant-time comparison, so response timing does not reveal how many characters matched. */
    public boolean matches(String expectedHash, String... parts) {
        return MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.UTF_8),
                hash(parts).getBytes(StandardCharsets.UTF_8));
    }

    /** URL-safe random token, e.g. a refresh token (32 bytes = 256 bits). */
    public static String randomToken(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    /** Uniform random numeric code with leading zeros, e.g. {@code "048213"}. */
    public static String randomDigits(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }
}
