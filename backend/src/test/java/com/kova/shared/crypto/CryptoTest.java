package com.kova.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kova.shared.security.SecurityProperties;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class CryptoTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY = Base64.getEncoder().encodeToString("x".repeat(32).getBytes());

    private static SecurityProperties props(String key) {
        return new SecurityProperties(key, key, key, "kova", null, null, null);
    }

    private final FieldEncryptor encryptor = new FieldEncryptor(props(KEY));
    private final SecretHasher hasher = new SecretHasher(props(KEY));

    @Test
    void encryptsAndDecrypts() {
        String sealed = encryptor.encrypt("vendor.bvn", "22212345678");
        assertThat(sealed).doesNotContain("22212345678");
        assertThat(encryptor.decrypt("vendor.bvn", sealed)).isEqualTo("22212345678");
    }

    @Test
    void sameValueEncryptsDifferentlyEachTime() {
        assertThat(encryptor.encrypt("c", "v")).isNotEqualTo(encryptor.encrypt("c", "v"));
    }

    @Test
    void wrongContextWrongKeyOrTamperingFails() {
        String sealed = encryptor.encrypt("vendor.bvn", "22212345678");
        assertThatThrownBy(() -> encryptor.decrypt("identity.totp", sealed)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new FieldEncryptor(props(OTHER_KEY)).decrypt("vendor.bvn", sealed))
                .isInstanceOf(IllegalStateException.class);

        byte[] bytes = Base64.getDecoder().decode(sealed);
        bytes[bytes.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(bytes);
        assertThatThrownBy(() -> encryptor.decrypt("vendor.bvn", tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void hashIsKeyedAndComparedSafely() {
        String hash = hasher.hash("otp", "BUYER_LOGIN", "a@b.ng", "123456");
        assertThat(hasher.matches(hash, "otp", "BUYER_LOGIN", "a@b.ng", "123456")).isTrue();
        assertThat(hasher.matches(hash, "otp", "BUYER_LOGIN", "a@b.ng", "123457")).isFalse();
        assertThat(new SecretHasher(props(OTHER_KEY)).hash("otp", "BUYER_LOGIN", "a@b.ng", "123456")).isNotEqualTo(hash);
    }

    @Test
    void randomValuesHaveTheRightShape() {
        assertThat(SecretHasher.randomDigits(6)).matches("\\d{6}");
        assertThat(SecretHasher.randomToken(32)).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    void refusesMissingOrShortKeys() {
        assertThatThrownBy(() -> Keys.decode("k", "")).hasMessageContaining("Missing secret");
        assertThatThrownBy(() -> Keys.decode("k", Base64.getEncoder().encodeToString(new byte[16])))
                .hasMessageContaining("at least 32 bytes");
        assertThatThrownBy(() -> Keys.decode("k", "not base64!")).hasMessageContaining("base64");
    }
}
