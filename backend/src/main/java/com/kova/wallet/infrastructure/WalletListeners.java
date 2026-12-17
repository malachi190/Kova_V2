package com.kova.wallet.infrastructure;

import com.kova.payments.api.PaymentEvents;
import com.kova.shared.config.WorkerSchedulingConfig;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.MessagingProperties;
import com.kova.wallet.api.WalletEvents;
import com.kova.wallet.application.WalletService;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Worker: {@code wallet.transfers} starts transfers for queued withdrawals and settles them when
 * Paystack reports (webhook). A Paystack outage throws → retry queues.
 */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class WalletListeners {

    static final String CONSUMER = "wallet.transfers";

    private final ConsumerSupport consumers;
    private final WalletService wallet;

    WalletListeners(ConsumerSupport consumers, WalletService wallet) {
        this.consumers = consumers;
        this.wallet = wallet;
    }

    @Bean
    Declarables walletTransferQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, WalletEvents.WITHDRAWAL_QUEUED,
                PaymentEvents.TRANSFER_UPDATED);
    }

    @RabbitListener(queues = "kova." + CONSUMER)
    void on(Message message, Channel channel) throws IOException {
        consumers.handle(CONSUMER, message, channel, envelope -> {
            if (WalletEvents.WITHDRAWAL_QUEUED.equals(envelope.type())) {
                wallet.startTransfer(UUID.fromString(envelope.payload().get("withdrawalId").asString()));
            } else {
                try {
                    wallet.check(UUID.fromString(envelope.payload().path("reference").asString("")));
                } catch (IllegalArgumentException notOurs) {
                    // a transfer Kova didn't make
                }
            }
        });
    }

    /** Stuck withdrawals (SYSTEM.md §7): no final answer after 10 minutes → ask Paystack. */
    @Component
    @Profile("worker")
    @ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
    static class StuckWithdrawals {

        private static final Logger log = LoggerFactory.getLogger(StuckWithdrawals.class);
        private final WalletService wallet;

        StuckWithdrawals(WalletService wallet) {
            this.wallet = wallet;
        }

        @Scheduled(fixedDelayString = "${kova.jobs.stuck-interval:10m}", initialDelayString = "50s")
        @SchedulerLock(name = "wallet.stuck-withdrawals", lockAtMostFor = "PT10M")
        void run() {
            for (UUID id : wallet.stuck(Duration.ofMinutes(10))) {
                try {
                    wallet.check(id);
                } catch (RuntimeException e) {
                    log.warn("Withdrawal check {} failed, will retry: {}", id, e.getMessage());
                }
            }
        }
    }
}
