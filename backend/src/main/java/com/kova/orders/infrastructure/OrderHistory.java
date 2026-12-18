package com.kova.orders.infrastructure;

import com.kova.orders.domain.Actor;
import com.kova.orders.domain.OrderStatus;
import com.kova.shared.id.UuidV7;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** {@code order_events}: one row per status change (append-only). */
@Component
public class OrderHistory {

    public record Entry(@Nullable OrderStatus from, OrderStatus to, Actor.Type actorType, @Nullable UUID actorId,
                        @Nullable String reason, Instant at) {
    }

    private final JdbcClient jdbc;

    OrderHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID orderId, @Nullable OrderStatus from, OrderStatus to, Actor actor, @Nullable String reason,
                       Instant at) {
        jdbc.sql("""
                        INSERT INTO order_events (id, order_id, from_status, to_status, actor_type, actor_id, reason, occurred_at)
                        VALUES (:id, :order, :from, :to, :type, :actor, :reason, :at)
                        """)
                .param("id", UuidV7.generate())
                .param("order", orderId)
                .param("from", from == null ? null : from.name())
                .param("to", to.name())
                .param("type", actor.type().name())
                .param("actor", actor.id())
                .param("reason", reason)
                .param("at", Timestamp.from(at))
                .update();
    }

    public List<Entry> of(UUID orderId) {
        return jdbc.sql("SELECT from_status, to_status, actor_type, actor_id, reason, occurred_at FROM order_events WHERE order_id = :id ORDER BY occurred_at, id")
                .param("id", orderId)
                .query((rs, i) -> new Entry(
                        rs.getString(1) == null ? null : OrderStatus.valueOf(rs.getString(1)),
                        OrderStatus.valueOf(rs.getString(2)),
                        Actor.Type.valueOf(rs.getString(3)),
                        rs.getObject(4, UUID.class),
                        rs.getString(5),
                        rs.getTimestamp(6).toInstant()))
                .list();
    }
}
