package com.kova.shared.outbox;

import com.kova.shared.messaging.EventEnvelope;
import com.kova.shared.messaging.MessagingProperties;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Worker-only. Every second, moves unsent outbox rows to RabbitMQ:
 * <ol>
 *   <li>Lock up to 100 unsent rows with {@code FOR UPDATE SKIP LOCKED}, so several workers can run
 *       side by side without publishing the same row twice.</li>
 *   <li>Publish each to {@code kova.events} (routing key = event type) and wait for publisher confirms.</li>
 *   <li>Mark them sent and commit.</li>
 * </ol>
 * If publishing fails the transaction rolls back and the rows are retried next tick.
 * Delivery is <b>at-least-once</b>: a crash between confirm and commit republishes,
 * which consumers absorb through {@code processed_messages}.
 */
@Component
@Profile("worker")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final RabbitTemplate rabbit;
    private final JsonMapper mapper;
    private final MessagingProperties properties;
    private final Clock clock;

    public OutboxRelay(JdbcClient jdbc, TransactionTemplate tx, RabbitTemplate rabbit, JsonMapper mapper,
                       MessagingProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.rabbit = rabbit;
        this.mapper = mapper;
        this.properties = properties;
        this.clock = clock;
    }

    record Row(UUID id, String type, int version, String payload, OffsetDateTime occurredAt) {
    }

    @Scheduled(fixedDelayString = "${kova.messaging.relay-interval:1s}")
    public void relay() {
        try {
            int published;
            do {
                published = relayBatch();
            } while (published == properties.relayBatchSize());
        } catch (RuntimeException e) {
            log.error("Outbox relay failed; will retry next tick", e);
        }
    }

    /** @return number of rows published in this batch */
    public int relayBatch() {
        Integer count = tx.execute(status -> {
            List<Row> rows = jdbc.sql("""
                            SELECT id, type, version, payload::text AS payload, occurred_at
                            FROM outbox
                            WHERE sent_at IS NULL
                            ORDER BY occurred_at, id
                            LIMIT :limit
                            FOR UPDATE SKIP LOCKED
                            """)
                    .param("limit", properties.relayBatchSize())
                    .query(Row.class)
                    .list();
            if (rows.isEmpty()) {
                return 0;
            }

            rabbit.invoke(ops -> {
                for (Row row : rows) {
                    ops.send(properties.exchange(), row.type(), toMessage(row));
                }
                ops.waitForConfirmsOrDie(properties.confirmTimeout().toMillis());
                return null;
            });

            jdbc.sql("UPDATE outbox SET sent_at = :now WHERE id IN (:ids)")
                    .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                    .param("ids", rows.stream().map(Row::id).toList())
                    .update();
            log.debug("Relayed {} outbox events", rows.size());
            return rows.size();
        });
        return count == null ? 0 : count;
    }

    private Message toMessage(Row row) {
        EventEnvelope envelope = new EventEnvelope(row.id(), row.type(), row.version(), row.occurredAt().toInstant(),
                mapper.readTree(row.payload()));
        return MessageBuilder.withBody(mapper.writeValueAsBytes(envelope))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(row.id().toString())
                .setType(row.type())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }
}
