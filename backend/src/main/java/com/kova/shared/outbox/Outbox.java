package com.kova.shared.outbox;

import com.kova.shared.id.UuidV7;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transactional outbox: records an event in the {@code outbox} table <b>inside the caller's
 * transaction</b>. If the business change commits, the event is guaranteed to be published later
 * by {@link OutboxRelay}; if it rolls back, the event never existed.
 * <p>
 * {@code MANDATORY} propagation makes it impossible to call this outside a transaction by mistake.
 */
@Component
public class Outbox {

    private final JdbcClient jdbc;
    private final JsonMapper mapper;
    private final Clock clock;

    public Outbox(JdbcClient jdbc, JsonMapper mapper, Clock clock) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** @param type dotted event name, also the routing key, e.g. {@code order.paid} */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID publish(String type, Object payload) {
        return publish(type, 1, payload);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID publish(String type, int version, Object payload) {
        UUID id = UuidV7.generate(clock);
        jdbc.sql("""
                        INSERT INTO outbox (id, type, version, payload, occurred_at)
                        VALUES (:id, :type, :version, CAST(:payload AS jsonb), :occurredAt)
                        """)
                .param("id", id)
                .param("type", type)
                .param("version", version)
                .param("payload", mapper.writeValueAsString(payload))
                .param("occurredAt", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        return id;
    }
}
