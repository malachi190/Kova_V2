package com.kova.shared.crypto;

import com.kova.shared.security.SecurityProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Encrypts sensitive fields (BVN, TOTP secrets) with AES-256-GCM before they reach the database.
 * <p>
 * Stored as base64 of {@code [version 1 byte][IV 12 bytes][ciphertext + 16-byte auth tag]}. GCM also
 * authenticates: a tampered value fails to decrypt instead of returning garbage. The version byte leaves
 * room for key rotation later.
 * <p>
 * {@code context} (e.g. {@code "vendor.bvn"}) is bound in as associated data, so a ciphertext copied
 * into a different column will not decrypt.
 */
@Component
public class FieldEncryptor {

    private static final byte VERSION = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public FieldEncryptor(SecurityProperties properties) {
        this.key = new SecretKeySpec(Arrays.copyOf(Keys.decode("kova.security.encryption-key",
                properties.encryptionKey()), 32), "AES");
    }

    public String encrypt(String context, String plaintext) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] sealed = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer out = ByteBuffer.allocate(1 + IV_BYTES + sealed.length).put(VERSION).put(iv).put(sealed);
            return Base64.getEncoder().encodeToString(out.array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String context, String stored) {
        ByteBuffer in = ByteBuffer.wrap(Base64.getDecoder().decode(stored));
        if (in.get() != VERSION) {
            throw new IllegalStateException("Unknown encryption version");
        }
        byte[] iv = new byte[IV_BYTES];
        in.get(iv);
        byte[] sealed = new byte[in.remaining()];
        in.get(sealed);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(sealed), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Decryption failed (wrong key, context or tampered value)", e);
        }
    }
}
