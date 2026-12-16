package com.kova.shared.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a consumer's handler with the guarantees from SYSTEM.md §6:
 * <ol>
 *   <li><b>Dedup:</b> inserts {@code (consumer, eventId)} into {@code processed_messages} in the same
 *       transaction as the handler. A redelivered message finds the row and is skipped.</li>
 *   <li><b>Manual ack</b> only after the transaction commits.</li>
 *   <li><b>Retry:</b> on failure the message is copied to the next retry queue (10s → 1m → 5m),
 *       then to the DLQ, and the original is acked.</li>
 * </ol>
 * Usage in a worker-only listener:
 * <pre>
 * &#64;RabbitListener(queues = "kova.notifications.order-paid")
 * void on(Message message, Channel channel) throws IOException {
 *     consumerSupport.handle("notifications.order-paid", message, channel, envelope -> { … });
 * }
 * </pre>
 */
@Component
public class ConsumerSupport {

    public static final String ATTEMPT_HEADER = "x-kova-attempt";
    public static final String ERROR_HEADER = "x-kova-error";

    private static final Logger log = LoggerFactory.getLogger(ConsumerSupport.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final RabbitTemplate rabbit;
    private final JsonMapper mapper;
    private final MessagingProperties properties;
    private final Clock clock;

    public ConsumerSupport(JdbcClient jdbc, TransactionTemplate tx, RabbitTemplate rabbit, JsonMapper mapper,
                           MessagingProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.rabbit = rabbit;
        this.mapper = mapper;
        this.properties = properties;
        this.clock = clock;
    }

    public void handle(String consumer, Message message, Channel channel, Consumer<EventEnvelope> handler)
            throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        EventEnvelope envelope;
        try {
            envelope = mapper.readValue(message.getBody(), EventEnvelope.class);
        } catch (JacksonException e) {
            log.error("Unreadable message for {}; sending to DLQ", consumer, e);
            channel.basicReject(deliveryTag, false); // main queue dead-letters it to the DLQ
            return;
        }

        try {
            tx.executeWithoutResult(status -> {
                if (!markProcessed(consumer, envelope)) {
                    log.info("Duplicate {} for {}; skipped", envelope.eventId(), consumer);
                    return;
                }
                handler.accept(envelope);
            });
            channel.basicAck(deliveryTag, false);
        } catch (RuntimeException e) {
            routeFailure(consumer, message, envelope, e);
            channel.basicAck(deliveryTag, false);
        }
    }

    private boolean markProcessed(String consumer, EventEnvelope envelope) {
        int inserted = jdbc.sql("""
                        INSERT INTO processed_messages (consumer, message_id, processed_at)
                        VALUES (:consumer, :messageId, :now)
                        ON CONFLICT DO NOTHING
                        """)
                .param("consumer", consumer)
                .param("messageId", envelope.eventId())
                .param("now", Instant.now(clock).atOffset(java.time.ZoneOffset.UTC))
                .update();
        return inserted == 1;
    }

    private void routeFailure(String consumer, Message message, EventEnvelope envelope, RuntimeException error) {
        int attempt = attemptOf(message);
        String target;
        if (attempt < properties.retryDelays().size()) {
            target = ConsumerQueues.retryQueue(consumer, attempt);
            log.warn("{} failed for {} (attempt {}); retrying in {}", consumer, envelope.eventId(), attempt + 1,
                    properties.retryDelays().get(attempt), error);
        } else {
            target = ConsumerQueues.deadLetterQueue(consumer);
            log.error("{} failed for {} after {} retries; parked in DLQ", consumer, envelope.eventId(), attempt, error);
        }

        MessageProperties props = message.getMessageProperties();
        props.setHeader(ATTEMPT_HEADER, attempt + 1);
        props.setHeader(ERROR_HEADER, truncate(error.toString(), 500));
        // Publish with confirms: if this throws, the original is not acked and RabbitMQ redelivers it.
        rabbit.invoke(ops -> {
            ops.send("", target, new Message(message.getBody(), props));
            ops.waitForConfirmsOrDie(properties.confirmTimeout().toMillis());
            return null;
        });
    }

    private static int attemptOf(Message message) {
        Object value = message.getMessageProperties().getHeader(ATTEMPT_HEADER);
        return value instanceof Number n ? n.intValue() : 0;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
