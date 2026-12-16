package com.kova.shared.messaging;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code kova.messaging.*} settings. Defaults follow SYSTEM.md §6.
 *
 * @param exchange      the one topic exchange all events go to
 * @param retryDelays   wait before each retry; its size is the number of retries before the DLQ
 * @param relayBatchSize how many outbox rows the relay publishes per transaction
 * @param confirmTimeout how long the relay waits for RabbitMQ publisher confirms
 */
@ConfigurationProperties("kova.messaging")
public record MessagingProperties(
        @DefaultValue("kova.events") String exchange,
        @DefaultValue({"10s", "1m", "5m"}) List<Duration> retryDelays,
        @DefaultValue("100") int relayBatchSize,
        @DefaultValue("10s") Duration confirmTimeout) {
}
