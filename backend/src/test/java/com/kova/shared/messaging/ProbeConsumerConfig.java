package com.kova.shared.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * A test-only consumer ({@code test.probe}, bound to {@code probe.#}) that counts how often its
 * handler runs per event and throws when the payload has {@code "fail": true}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ProbeConsumerConfig {

    public static final String CONSUMER = "test.probe";

    @Bean
    Declarables probeQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, "probe.#");
    }

    @Bean
    ProbeListener probeListener(ConsumerSupport consumerSupport) {
        return new ProbeListener(consumerSupport);
    }

    public static class ProbeListener {

        private final ConsumerSupport consumerSupport;
        private final Map<UUID, AtomicInteger> calls = new ConcurrentHashMap<>();

        ProbeListener(ConsumerSupport consumerSupport) {
            this.consumerSupport = consumerSupport;
        }

        @RabbitListener(queues = "kova." + CONSUMER)
        void on(Message message, Channel channel) throws IOException {
            consumerSupport.handle(CONSUMER, message, channel, envelope -> {
                calls.computeIfAbsent(envelope.eventId(), id -> new AtomicInteger()).incrementAndGet();
                if (envelope.payload().path("fail").asBoolean(false)) {
                    throw new IllegalStateException("boom");
                }
            });
        }

        public int callsFor(UUID eventId) {
            AtomicInteger count = calls.get(eventId);
            return count == null ? 0 : count.get();
        }
    }
}
