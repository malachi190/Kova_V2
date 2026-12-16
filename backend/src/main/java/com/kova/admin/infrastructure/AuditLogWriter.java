package com.kova.admin.infrastructure;

import com.kova.shared.audit.AuditTrail;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.EventEnvelope;
import com.kova.shared.messaging.MessagingProperties;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** Worker: turns {@code audit.recorded} events into {@code audit_log} rows. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class AuditLogWriter {

    static final String CONSUMER = "admin.audit";

    private final ConsumerSupport consumerSupport;
    private final JdbcClient jdbc;

    AuditLogWriter(ConsumerSupport consumerSupport, JdbcClient jdbc) {
        this.consumerSupport = consumerSupport;
        this.jdbc = jdbc;
    }

    @Bean
    Declarables auditQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, AuditTrail.EVENT_TYPE);
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumerSupport.handle(CONSUMER, message, channel, this::write);
    }

    void write(EventEnvelope envelope) {
        JsonNode p = envelope.payload();
        jdbc.sql("""
                        INSERT INTO audit_log (id, occurred_at, action, actor_id, target_type, target_id,
                                               before, after, ip, user_agent, request_id)
                        VALUES (:id, :occurredAt, :action, :actorId, :targetType, :targetId,
                                CAST(:before AS jsonb), CAST(:after AS jsonb), :ip, :userAgent, :requestId)
                        ON CONFLICT (id) DO NOTHING
                        """)
                .param("id", envelope.eventId())
                .param("occurredAt", Instant.parse(p.get("occurredAt").asString()).atOffset(ZoneOffset.UTC))
                .param("action", p.get("action").asString())
                .param("actorId", text(p, "actorId") == null ? null : UUID.fromString(text(p, "actorId")))
                .param("targetType", p.get("targetType").asString())
                .param("targetId", p.get("targetId").asString())
                .param("before", json(p, "before"))
                .param("after", json(p, "after"))
                .param("ip", text(p, "ip"))
                .param("userAgent", text(p, "userAgent"))
                .param("requestId", text(p, "requestId"))
                .update();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    private static String json(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.toString();
    }
}
