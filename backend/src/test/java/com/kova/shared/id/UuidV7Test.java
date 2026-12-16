package com.kova.shared.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidV7Test {

    @Test
    void hasVersion7AndRfcVariant() {
        UUID id = UuidV7.generate();
        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void encodesTheTimestamp() {
        Instant now = Instant.parse("2026-12-15T10:15:30.123Z");
        UUID id = UuidV7.generate(Clock.fixed(now, ZoneOffset.UTC));
        assertThat(UuidV7.timestampOf(id)).isEqualTo(now);
    }

    @Test
    void sortsByCreationTime() {
        UUID earlier = UuidV7.generate(Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        UUID later = UuidV7.generate(Clock.fixed(Instant.parse("2026-01-01T00:00:00.001Z"), ZoneOffset.UTC));
        // Postgres compares uuid bytes left to right; String order matches that for v7.
        assertThat(earlier.toString()).isLessThan(later.toString());
    }

    @Test
    void isUnique() {
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < 100_000; i++) {
            ids.add(UuidV7.generate());
        }
        assertThat(ids).hasSize(100_000);
    }
}
