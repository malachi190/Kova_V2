package com.kova.identity.infrastructure;

import com.kova.shared.maintenance.Cleanup;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Refresh tokens that expired more than a day ago: they can no longer be used or replayed. */
@Component
class RefreshTokenCleanup implements Cleanup {

    private final JdbcClient jdbc;

    RefreshTokenCleanup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String name() {
        return "expired refresh tokens";
    }

    @Override
    public int clean(Instant now) {
        return jdbc.sql("DELETE FROM refresh_tokens WHERE expires_at < :t")
                .param("t", Timestamp.from(now.minus(Duration.ofDays(1)))).update();
    }
}
