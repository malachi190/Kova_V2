package com.kova.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TotpTest {

    /** RFC 6238 appendix B test secret (SHA-1). */
    private static final String RFC_SECRET = Base32.encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void matchesRfc6238TestVectors() {
        // RFC values are 8 digits; a 6-digit code is the last 6 of them.
        assertThat(Totp.code(Base32.decode(RFC_SECRET), Totp.stepAt(Instant.ofEpochSecond(59)), 8)).isEqualTo("94287082");
        assertThat(Totp.code(Base32.decode(RFC_SECRET), Totp.stepAt(Instant.ofEpochSecond(1111111109)), 8))
                .isEqualTo("07081804");
        assertThat(Totp.codeAt(RFC_SECRET, Totp.stepAt(Instant.ofEpochSecond(1234567890)))).isEqualTo("005924");
    }

    @Test
    void acceptsCurrentAndNeighbourStepsOnly() {
        Instant now = Instant.ofEpochSecond(1_800_000_000L);
        long step = Totp.stepAt(now);
        assertThat(Totp.verify(RFC_SECRET, Totp.codeAt(RFC_SECRET, step), now, -1)).hasValue(step);
        assertThat(Totp.verify(RFC_SECRET, Totp.codeAt(RFC_SECRET, step - 1), now, -1)).hasValue(step - 1);
        assertThat(Totp.verify(RFC_SECRET, Totp.codeAt(RFC_SECRET, step + 1), now, -1)).hasValue(step + 1);
        assertThat(Totp.verify(RFC_SECRET, Totp.codeAt(RFC_SECRET, step - 2), now, -1)).isEmpty();
    }

    @Test
    void refusesReplayOfAnUsedStep() {
        Instant now = Instant.ofEpochSecond(1_800_000_000L);
        long step = Totp.stepAt(now);
        String code = Totp.codeAt(RFC_SECRET, step);
        assertThat(Totp.verify(RFC_SECRET, code, now, step)).isEmpty();
    }

    @Test
    void rejectsMalformedCodes() {
        Instant now = Instant.now();
        assertThat(Totp.verify(RFC_SECRET, "12345", now, -1)).isEmpty();
        assertThat(Totp.verify(RFC_SECRET, "abcdef", now, -1)).isEmpty();
        assertThat(Totp.verify(RFC_SECRET, null, now, -1)).isEmpty();
    }

    @Test
    void newSecretsAreBase32AndDistinct() {
        String a = Totp.newSecret();
        assertThat(a).matches("[A-Z2-7]{32}");
        assertThat(Totp.newSecret()).isNotEqualTo(a);
        assertThat(Base32.encode(Base32.decode(a))).isEqualTo(a);
    }

    @Test
    void otpauthUriHasIssuerAndAccount() {
        assertThat(Totp.otpauthUri("Kova", "ada@kova.ng", "ABC"))
                .startsWith("otpauth://totp/Kova:ada%40kova.ng?secret=ABC&issuer=Kova");
    }
}
