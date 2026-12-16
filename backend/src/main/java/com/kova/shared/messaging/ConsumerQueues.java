package com.kova.shared.messaging;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/**
 * Builds the queue set for one consumer. For consumer {@code notifications.order-paid}:
 * <pre>
 * kova.notifications.order-paid            main queue, bound to kova.events with the given keys
 * kova.notifications.order-paid.retry.0    TTL 10s, then dead-letters back to the main queue
 * kova.notifications.order-paid.retry.1    TTL 1m
 * kova.notifications.order-paid.retry.2    TTL 5m
 * kova.notifications.order-paid.dlq        parked messages for an admin to inspect / replay
 * </pre>
 * Retry and DLQ queues are reached through the default exchange (routing key = queue name),
 * so no extra exchanges are needed. A message the main queue rejects goes straight to the DLQ.
 */
public final class ConsumerQueues {

    private ConsumerQueues() {
    }

    public static String mainQueue(String consumer) {
        return "kova." + consumer;
    }

    public static String retryQueue(String consumer, int attempt) {
        return mainQueue(consumer) + ".retry." + attempt;
    }

    public static String deadLetterQueue(String consumer) {
        return mainQueue(consumer) + ".dlq";
    }

    /** Use as a {@code @Bean} so Spring AMQP declares everything on startup. */
    public static Declarables declare(String consumer, TopicExchange exchange, MessagingProperties properties,
                                      String... bindingKeys) {
        List<Declarable> declarables = new ArrayList<>();

        Queue main = QueueBuilder.durable(mainQueue(consumer))
                .deadLetterExchange("")
                .deadLetterRoutingKey(deadLetterQueue(consumer))
                .build();
        declarables.add(main);
        for (String key : bindingKeys) {
            Binding binding = BindingBuilder.bind(main).to(exchange).with(key);
            declarables.add(binding);
        }

        List<Duration> delays = properties.retryDelays();
        for (int attempt = 0; attempt < delays.size(); attempt++) {
            declarables.add(QueueBuilder.durable(retryQueue(consumer, attempt))
                    .ttl((int) delays.get(attempt).toMillis())
                    .deadLetterExchange("")
                    .deadLetterRoutingKey(mainQueue(consumer))
                    .build());
        }

        declarables.add(QueueBuilder.durable(deadLetterQueue(consumer)).build());
        return new Declarables(declarables);
    }
}
