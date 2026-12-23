package com.kova.catalog.infrastructure;

import com.kova.identity.api.IdentityEvents;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.MessagingProperties;
import com.kova.vendor.api.VendorDirectory;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.util.UUID;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Worker: an account was suspended → take its listings off sale. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class SuspensionListener {

    static final String CONSUMER = "catalog.suspensions";

    private final ConsumerSupport consumers;
    private final VendorDirectory vendors;
    private final ListingRepository listings;
    private final Clock clock;

    SuspensionListener(ConsumerSupport consumers, VendorDirectory vendors, ListingRepository listings, Clock clock) {
        this.consumers = consumers;
        this.vendors = vendors;
        this.listings = listings;
        this.clock = clock;
    }

    @Bean
    Declarables suspensionQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, IdentityEvents.SUSPENDED);
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumers.handle(CONSUMER, message, channel, envelope ->
                vendors.findByUserId(UUID.fromString(envelope.payload().get("userId").asString()))
                        .ifPresent(v -> listings.pauseAll(v.id(), clock.instant())));
    }
}
