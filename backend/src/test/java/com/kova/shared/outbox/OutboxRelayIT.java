package com.kova.shared.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.shared.messaging.EventEnvelope;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class OutboxRelayIT extends IntegrationTest {

    @Autowired Outbox outbox;
    @Autowired TransactionTemplate tx;
    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin admin;
    @Autowired TopicExchange kovaEventsExchange;
    @Autowired JdbcClient jdbc;
    @Autowired JsonMapper mapper;

    @Test
    void committedEventIsPublishedWithEnvelopeAndMarkedSent() {
        String queue = spyQueue("relaytest.created");

        UUID eventId = tx.execute(status -> outbox.publish("relaytest.created", Map.of("hello", "world")));

        Message message = rabbit.receive(queue, 10_000);
        assertThat(message).isNotNull();
        EventEnvelope envelope = mapper.readValue(message.getBody(), EventEnvelope.class);
        assertThat(envelope.eventId()).isEqualTo(eventId);
        assertThat(envelope.type()).isEqualTo("relaytest.created");
        assertThat(envelope.version()).isEqualTo(1);
        assertThat(envelope.occurredAt()).isNotNull();
        assertThat(envelope.payload().get("hello").asString()).isEqualTo("world");
        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());

        await().atMost(Duration.ofSeconds(5)).until(() -> sentAt(eventId) != null);
    }

    @Test
    void rolledBackEventIsNeverPublished() {
        String queue = spyQueue("relaytest.rolledback");

        tx.executeWithoutResult(status -> {
            outbox.publish("relaytest.rolledback", Map.of());
            status.setRollbackOnly();
        });

        assertThat(rabbit.receive(queue, 1_500)).isNull();
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE type = 'relaytest.rolledback'")
                .query(Long.class).single()).isZero();
    }

    @Test
    void refusesToWriteOutsideATransaction() {
        assertThatThrownBy(() -> outbox.publish("relaytest.notx", Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private String spyQueue(String routingKey) {
        Queue queue = new AnonymousQueue();
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(kovaEventsExchange).with(routingKey));
        return queue.getName();
    }

    private Object sentAt(UUID id) {
        return jdbc.sql("SELECT sent_at FROM outbox WHERE id = :id").param("id", id)
                .query((rs, n) -> rs.getObject("sent_at")).single();
    }
}
