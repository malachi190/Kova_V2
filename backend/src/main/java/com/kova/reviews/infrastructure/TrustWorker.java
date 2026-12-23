package com.kova.reviews.infrastructure;

import com.kova.disputes.api.DisputeEvents;
import com.kova.orders.api.OrderEvents;
import com.kova.reviews.api.ReviewEvents;
import com.kova.reviews.application.PeopleReportService;
import com.kova.reviews.application.TrustService;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.MessagingProperties;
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
import tools.jackson.databind.JsonNode;

/** Worker: anything that changes a seller's record → recount it. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class TrustWorker {

    static final String CONSUMER = "reviews.trust";

    private final ConsumerSupport consumers;
    private final TrustService trust;
    private final PeopleReportService reports;

    TrustWorker(ConsumerSupport consumers, TrustService trust, PeopleReportService reports) {
        this.consumers = consumers;
        this.trust = trust;
        this.reports = reports;
    }

    @Bean
    Declarables trustQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, OrderEvents.SHIPPED, OrderEvents.COMPLETED,
                OrderEvents.REFUND_REQUESTED, DisputeEvents.RESOLVED, ReviewEvents.POSTED, ReviewEvents.CHANGED);
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumers.handle(CONSUMER, message, channel, envelope -> {
            JsonNode p = envelope.payload();
            UUID vendor = UUID.fromString(p.get("vendorId").asString());
            trust.refresh(vendor);
            if (envelope.type().equals(DisputeEvents.RESOLVED)) {
                reports.afterDispute(UUID.fromString(p.get("orderId").asString()), UUID.fromString(p.get("buyerId").asString()), vendor,
                        "RELEASED_TO_SELLER".equals(p.path("resolution").asString("")));
            }
        });
    }
}
