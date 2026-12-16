package com.kova.notifications.infrastructure;

import com.kova.notifications.application.EmailSender;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.EventEnvelope;
import com.kova.shared.messaging.MessagingProperties;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import tools.jackson.databind.JsonNode;

/**
 * Worker: emails the vendor when KYC is verified or rejected. Reads the event as plain JSON, so
 * notifications does not depend on the vendor module's classes.
 */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class KycResultEmailListener {

    static final String CONSUMER = "notifications.vendor-kyc";

    private final ConsumerSupport consumerSupport;
    private final EmailSender email;
    private final TemplateEngine templates;

    KycResultEmailListener(ConsumerSupport consumerSupport, EmailSender email, TemplateEngine templates) {
        this.consumerSupport = consumerSupport;
        this.email = email;
        this.templates = templates;
    }

    @Bean
    Declarables vendorKycEmailQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties,
                "vendor.kyc-verified", "vendor.kyc-rejected");
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumerSupport.handle(CONSUMER, message, channel, this::send);
    }

    void send(EventEnvelope envelope) {
        JsonNode p = envelope.payload();
        boolean verified = envelope.type().equals("vendor.kyc-verified");
        Map<String, Object> vars = new HashMap<>();
        vars.put("verified", verified);
        vars.put("storeName", p.get("storeName").asString());
        vars.put("reason", p.has("reason") ? p.get("reason").asString() : null);
        Context context = new Context();
        context.setVariables(vars);
        String subject = verified ? "You're verified: start selling on Kova" : "We couldn't verify your identity";
        email.send(p.get("email").asString(), subject, templates.process("email/kyc-result", context));
    }
}
