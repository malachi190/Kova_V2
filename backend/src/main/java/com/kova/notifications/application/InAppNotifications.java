package com.kova.notifications.application;

import com.kova.shared.id.UuidV7;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The bell: per-user notifications and the unread count. */
@Service
public class InAppNotifications {

    public record Item(UUID id, String kind, String title, String body, String link, @Nullable Instant readAt,
                       Instant createdAt) {
    }

    private final JdbcClient jdbc;
    private final Clock clock;

    InAppNotifications(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public void add(UUID userId, String kind, String title, String body, String link) {
        jdbc.sql("""
                        INSERT INTO notifications (id, user_id, kind, title, body, link, created_at)
                        VALUES (:id, :user, :kind, :title, :body, :link, :now)
                        """)
                .param("id", UuidV7.generate(clock)).param("user", userId).param("kind", kind).param("title", title)
                .param("body", body).param("link", link).param("now", Timestamp.from(clock.instant()))
                .update();
    }

    @Transactional(readOnly = true)
    public List<Item> recent(UUID userId, int limit) {
        return jdbc.sql("SELECT id, kind, title, body, link, read_at, created_at FROM notifications WHERE user_id = :user ORDER BY created_at DESC LIMIT :limit")
                .param("user", userId).param("limit", limit)
                .query((rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(),
                        rs.getTimestamp(7).toInstant()))
                .list();
    }

    public long unread(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :user AND read_at IS NULL")
                .param("user", userId).query(Long.class).single();
    }

    /** Marks the given ones read, or all when {@code ids} is empty. */
    @Transactional
    public void markRead(UUID userId, List<UUID> ids) {
        Timestamp now = Timestamp.from(clock.instant());
        if (ids.isEmpty()) {
            jdbc.sql("UPDATE notifications SET read_at = :now WHERE user_id = :user AND read_at IS NULL")
                    .param("now", now).param("user", userId).update();
        } else {
            jdbc.sql("UPDATE notifications SET read_at = :now WHERE user_id = :user AND read_at IS NULL AND id IN (:ids)")
                    .param("now", now).param("user", userId).param("ids", ids).update();
        }
    }
}
