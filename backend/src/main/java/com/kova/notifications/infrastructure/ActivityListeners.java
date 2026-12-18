package com.kova.notifications.infrastructure;

import com.kova.disputes.api.DisputeEvents;
import com.kova.identity.api.IdentityEvents;
import com.kova.notifications.application.ActivityMessages;
import com.kova.notifications.application.EmailSender;
import com.kova.notifications.application.EmailTemplates;
import com.kova.notifications.application.InAppNotifications;
import com.kova.orders.api.OrderEvents;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.MessagingProperties;
import com.kova.wallet.api.WalletEvents;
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

/**
 * Worker: two consumers of the same events, so a slow email provider never delays the bell.
 * {@code notifications.in-app} writes the bell rows; {@code notifications.email} sends the emails.
 */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class ActivityListeners {

    static final String IN_APP = "notifications.in-app";
    static final String EMAIL = "notifications.email";
    static final String[] EVENTS = {
            OrderEvents.PAID, OrderEvents.PAYMENT_FLAGGED, OrderEvents.SHIPPED, OrderEvents.SHIP_OVERDUE,
            OrderEvents.COMPLETED, OrderEvents.EXPIRED, OrderEvents.REFUND_REQUESTED, OrderEvents.REFUNDED,
            OrderEvents.REFUND_FAILED, OrderEvents.SHIP_REMINDER, OrderEvents.CONFIRM_REMINDER,
            WalletEvents.WITHDRAWAL_SUCCEEDED, WalletEvents.WITHDRAWAL_FAILED, WalletEvents.WITHDRAWAL_REJECTED,
            WalletEvents.WITHDRAWAL_REVERSED, WalletEvents.WITHDRAWAL_AWAITING_APPROVAL,
            DisputeEvents.OPENED, DisputeEvents.RESPONDED, DisputeEvents.ESCALATED, DisputeEvents.RESOLVED,
            IdentityEvents.PASSWORD_CHANGED};

    private final ConsumerSupport consumers;
    private final ActivityMessages messages;
    private final InAppNotifications inApp;
    private final EmailSender email;
    private final EmailTemplates templates;

    ActivityListeners(ConsumerSupport consumers, ActivityMessages messages, InAppNotifications inApp, EmailSender email,
                      EmailTemplates templates) {
        this.consumers = consumers;
        this.messages = messages;
        this.inApp = inApp;
        this.email = email;
        this.templates = templates;
    }

    @Bean
    Declarables inAppQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(IN_APP, kovaEventsExchange, properties, EVENTS);
    }

    @Bean
    Declarables emailQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(EMAIL, kovaEventsExchange, properties, EVENTS);
    }

    @RabbitListener(queues = "kova." + IN_APP)
    void onInApp(Message message, Channel channel) throws IOException {
        consumers.handle(IN_APP, message, channel, envelope -> {
            for (ActivityMessages.Message m : messages.of(envelope)) {
                inApp.add(m.userId(), m.kind(), m.title(), m.body(), m.link());
            }
        });
    }

    @RabbitListener(queues = "kova." + EMAIL)
    void onEmail(Message message, Channel channel) throws IOException {
        consumers.handle(EMAIL, message, channel, envelope -> {
            for (ActivityMessages.Message m : messages.of(envelope)) {
                if (m.email()) {
                    String to = messages.email(m.userId());
                    if (to != null) {
                        email.send(to, m.title(), render(m));
                    }
                }
            }
        });
    }

    private String render(ActivityMessages.Message m) {
        Map<String, Object> vars = new HashMap<>();
        vars.put("pill", m.pill());
        vars.put("title", m.title());
        vars.put("message", m.body());
        vars.put("rows", m.rows().entrySet().stream().map(e -> Map.of("label", e.getKey(), "value", e.getValue())).toList());
        vars.put("ctaLabel", m.ctaLabel());
        vars.put("ctaUrl", templates.siteUrl() + m.link());
        vars.put("secondaryLabel", m.secondaryLabel() == null ? "" : m.secondaryLabel());
        vars.put("secondaryUrl", m.secondaryLink() == null ? null : templates.siteUrl() + m.secondaryLink());
        return templates.render("notice", vars);
    }

}
