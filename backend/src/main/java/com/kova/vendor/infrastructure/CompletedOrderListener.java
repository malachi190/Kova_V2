package com.kova.vendor.infrastructure;

import com.kova.orders.api.OrderEvents;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.MessagingProperties;
import com.kova.vendor.application.VendorService;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Counts completed orders per store; tier NEW ends after five (SYSTEM.md §11.2). */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class CompletedOrderListener {

    static final String CONSUMER = "vendor.completed-orders";

    private final ConsumerSupport consumers;
    private final VendorService vendors;

    CompletedOrderListener(ConsumerSupport consumers, VendorService vendors) {
        this.consumers = consumers;
        this.vendors = vendors;
    }

    @Bean
    Declarables completedOrderQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, OrderEvents.COMPLETED);
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumers.handle(CONSUMER, message, channel,
                envelope -> vendors.orderCompleted(UUID.fromString(envelope.payload().get("vendorId").asString())));
    }
}
