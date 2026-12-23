package com.kova.orders.infrastructure;

import com.kova.orders.api.OrderEvents;
import com.kova.orders.application.OrderService;
import com.kova.orders.application.RefundService;
import com.kova.payments.api.PaymentEvents;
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

/**
 * Worker consumers for orders:
 * <ul>
 *   <li>{@code orders.payment}: Paystack said a charge succeeded → verify and mark paid</li>
 *   <li>{@code orders.refund}: an order entered REFUNDING → ask Paystack; Paystack said a refund finished → settle</li>
 * </ul>
 * A Paystack outage throws, so the message goes through the retry queues.
 */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class OrderListeners {

    static final String PAYMENT = "orders.payment";
    static final String REFUND = "orders.refund";

    private final ConsumerSupport consumers;
    private final OrderService orders;
    private final RefundService refunds;

    OrderListeners(ConsumerSupport consumers, OrderService orders, RefundService refunds) {
        this.consumers = consumers;
        this.orders = orders;
        this.refunds = refunds;
    }

    @Bean
    Declarables orderPaymentQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(PAYMENT, kovaEventsExchange, properties, PaymentEvents.CHARGE_SUCCEEDED);
    }

    @Bean
    Declarables orderRefundQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(REFUND, kovaEventsExchange, properties, OrderEvents.REFUND_REQUESTED,
                PaymentEvents.REFUND_UPDATED);
    }

    @RabbitListener(queues = "kova." + PAYMENT)
    void onCharge(Message message, Channel channel) throws IOException {
        consumers.handle(PAYMENT, message, channel, envelope -> {
            UUID checkoutId = parse(envelope.payload().path("reference").asString(""));
            if (checkoutId != null) {
                orders.confirmCheckout(checkoutId);
            }
        });
    }

    @RabbitListener(queues = "kova." + REFUND)
    void onRefund(Message message, Channel channel) throws IOException {
        consumers.handle(REFUND, message, channel, envelope -> {
            if (OrderEvents.REFUND_REQUESTED.equals(envelope.type())) {
                refunds.request(UUID.fromString(envelope.payload().get("orderId").asString()));
            } else {
                UUID checkoutId = parse(envelope.payload().path("reference").asString(""));
                if (checkoutId != null) {
                    refunds.checkAll(checkoutId);
                }
            }
        });
    }

    /** References that aren't ours (e.g. a payment made outside Kova) are ignored. */
    private static UUID parse(String reference) {
        try {
            return UUID.fromString(reference);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
