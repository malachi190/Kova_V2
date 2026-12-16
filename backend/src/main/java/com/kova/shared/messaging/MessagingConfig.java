package com.kova.shared.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Declares the single topic exchange. Each consumer declares its own queues with {@link ConsumerQueues}. */
@Configuration(proxyBeanMethods = false)
public class MessagingConfig {

    @Bean
    TopicExchange kovaEventsExchange(MessagingProperties properties) {
        return new TopicExchange(properties.exchange(), true, false);
    }
}
