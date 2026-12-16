package com.kova.shared.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.shared.id.UuidV7;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

class ConsumerSupportIT extends IntegrationTest {

    private static final String DLQ = ConsumerQueues.deadLetterQueue(ProbeConsumerConfig.CONSUMER);

    @Autowired RabbitTemplate rabbit;
    @Autowired JsonMapper mapper;
    @Autowired JdbcClient jdbc;
    @Autowired ProbeConsumerConfig.ProbeListener probe;

    @Test
    void duplicateDeliveryIsProcessedOnce() {
        UUID eventId = UuidV7.generate();
        Message message = envelope(eventId, "{\"fail\":false}");

        rabbit.send("kova.events", "probe.ping", message);
        rabbit.send("kova.events", "probe.ping", message);

        await().atMost(Duration.ofSeconds(10)).until(() -> probe.callsFor(eventId) == 1);
        await().during(Duration.ofMillis(800)).atMost(Duration.ofSeconds(3)).until(() -> probe.callsFor(eventId) == 1);
        assertThat(processedRows(eventId)).isEqualTo(1);
    }

    @Test
    void failingHandlerIsRetriedThenParkedInDlq() {
        UUID eventId = UuidV7.generate();
        rabbit.send("kova.events", "probe.ping", envelope(eventId, "{\"fail\":true}"));

        Message parked = awaitDlqMessage(eventId.toString());

        assertThat(probe.callsFor(eventId)).isEqualTo(4); // first try + 3 retries
        assertThat(parked.getMessageProperties().<Integer>getHeader(ConsumerSupport.ATTEMPT_HEADER)).isEqualTo(4);
        assertThat(parked.getMessageProperties().<String>getHeader(ConsumerSupport.ERROR_HEADER)).contains("boom");
        assertThat(processedRows(eventId)).isZero(); // each failed attempt rolled back its dedup row
    }

    @Test
    void unreadableMessageGoesStraightToDlq() {
        String marker = "not-json-" + UUID.randomUUID();
        rabbit.send("kova.events", "probe.garbage",
                MessageBuilder.withBody(marker.getBytes(StandardCharsets.UTF_8)).build());

        Message parked = awaitDlqMessage(marker);
        assertThat(new String(parked.getBody(), StandardCharsets.UTF_8)).isEqualTo(marker);
    }

    private Message awaitDlqMessage(String bodyContains) {
        AtomicReference<Message> found = new AtomicReference<>();
        await().atMost(Duration.ofSeconds(15)).until(() -> {
            Message m = rabbit.receive(DLQ, 200);
            if (m != null && new String(m.getBody(), StandardCharsets.UTF_8).contains(bodyContains)) {
                found.set(m);
            }
            return found.get() != null;
        });
        return found.get();
    }

    private Message envelope(UUID eventId, String payloadJson) {
        EventEnvelope envelope = new EventEnvelope(eventId, "probe.ping", 1, Instant.now(), mapper.readTree(payloadJson));
        return MessageBuilder.withBody(mapper.writeValueAsBytes(envelope)).setMessageId(eventId.toString()).build();
    }

    private long processedRows(UUID eventId) {
        return jdbc.sql("SELECT count(*) FROM processed_messages WHERE consumer = :c AND message_id = :id")
                .param("c", ProbeConsumerConfig.CONSUMER)
                .param("id", eventId)
                .query(Long.class)
                .single();
    }
}
