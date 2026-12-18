package com.kova.notifications.infrastructure;

import com.kova.notifications.application.EmailRejectedException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends each email of an event <b>at most once per recipient</b>, even when the event is retried.
 * <p>
 * One event can email several people (order paid → buyer and seller). If one send fails, the whole
 * event is retried; without this, everyone already emailed would get the email again. So each
 * successful send is recorded in {@code processed_messages} under its own key, in its <b>own</b>
 * transaction (it must survive the retry's rollback), and checked before sending.
 * A permanent refusal ({@link EmailRejectedException}) is recorded too and not retried.
 */
@Component
class SentEmails {

    private static final Logger log = LoggerFactory.getLogger(SentEmails.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate own;
    private final Clock clock;

    SentEmails(JdbcClient jdbc, PlatformTransactionManager transactions, Clock clock) {
        this.jdbc = jdbc;
        this.own = new TransactionTemplate(transactions);
        this.own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /**
     * @param key who and what, e.g. {@code order.paid/<userId>}
     * @throws RuntimeException a temporary failure: retry the event later (this recipient wasn't recorded)
     */
    void sendOnce(UUID eventId, String key, Runnable send) {
        String consumer = "notifications.email/" + key;
        if (Boolean.TRUE.equals(own.execute(s -> sent(consumer, eventId)))) {
            log.info("Email {} for {} already sent; skipped", key, eventId);
            return;
        }
        try {
            send.run();
        } catch (EmailRejectedException e) {
            log.warn("Email {} for {} refused by the mail server; not retrying: {}", key, eventId, e.getMessage());
        }
        own.executeWithoutResult(s -> record(consumer, eventId));
    }

    private boolean sent(String consumer, UUID eventId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM processed_messages WHERE consumer = :c AND message_id = :id)")
                .param("c", consumer).param("id", eventId).query(Boolean.class).single();
    }

    private void record(String consumer, UUID eventId) {
        jdbc.sql("""
                        INSERT INTO processed_messages (consumer, message_id, processed_at)
                        VALUES (:c, :id, :now) ON CONFLICT DO NOTHING
                        """)
                .param("c", consumer).param("id", eventId).param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
    }
}
