package com.kova.vendor.infrastructure;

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

/** Worker: runs the BVN check for every {@code vendor.kyc-submitted} event. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class KycCheckListener {

    static final String CONSUMER = "vendor.kyc-check";

    private final ConsumerSupport consumerSupport;
    private final VendorService vendors;

    KycCheckListener(ConsumerSupport consumerSupport, VendorService vendors) {
        this.consumerSupport = consumerSupport;
        this.vendors = vendors;
    }

    @Bean
    Declarables kycCheckQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, VendorService.KYC_SUBMITTED);
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumerSupport.handle(CONSUMER, message, channel, envelope ->
                vendors.processKyc(UUID.fromString(envelope.payload().get("vendorId").asString())));
    }
}
