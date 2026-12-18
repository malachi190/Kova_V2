package com.kova.shared.maintenance;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Consumer dedup rows older than 30 days (RabbitMQ never redelivers that late) and outbox rows
 * RabbitMQ confirmed more than 7 days ago.
 */
@Component
class MessagingCleanup implements Cleanup {

    static final Duration DEDUP_KEPT = Duration.ofDays(30);
    static final Duration SENT_OUTBOX_KEPT = Duration.ofDays(7);

    private final JdbcClient jdbc;

    MessagingCleanup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String name() {
        return "processed messages + sent outbox";
    }

    @Override
    public int clean(Instant now) {
        int dedup = jdbc.sql("DELETE FROM processed_messages WHERE processed_at < :t")
                .param("t", Timestamp.from(now.minus(DEDUP_KEPT))).update();
        int outbox = jdbc.sql("DELETE FROM outbox WHERE sent_at IS NOT NULL AND sent_at < :t")
                .param("t", Timestamp.from(now.minus(SENT_OUTBOX_KEPT))).update();
        return dedup + outbox;
    }
}
