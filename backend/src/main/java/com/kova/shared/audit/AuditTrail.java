package com.kova.shared.audit;

import com.kova.shared.outbox.Outbox;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.web.ClientInfo;
import com.kova.shared.web.RequestIdFilter;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records who did what, when, from where, with before/after values (SYSTEM.md §19).
 * <p>
 * The entry goes into the outbox <b>in the caller's transaction</b>: if the action rolls back, so does
 * its audit entry, and a committed action always gets one. The {@code admin} module's worker consumer
 * writes it to {@code audit_log}. Never put secrets (passwords, codes, full BVN) in before/after.
 */
@Component
public class AuditTrail {

    public static final String EVENT_TYPE = "audit.recorded";

    /** What is published. {@code actorId} is null for anonymous or system actions. */
    public record Entry(String action, @Nullable UUID actorId, String targetType, String targetId,
                        @Nullable Object before, @Nullable Object after,
                        @Nullable String ip, @Nullable String userAgent, @Nullable String requestId,
                        Instant occurredAt) {
    }

    private final Outbox outbox;
    private final Clock clock;

    public AuditTrail(Outbox outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Actor = the signed-in user, if any. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String targetType, Object targetId, @Nullable Object before,
                       @Nullable Object after) {
        record(action, CurrentUser.find().orElse(null), targetType, targetId, before, after);
    }

    /** Explicit actor, e.g. during login before the request is authenticated. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, @Nullable UUID actorId, String targetType, Object targetId,
                       @Nullable Object before, @Nullable Object after) {
        ClientInfo client = ClientInfo.current();
        outbox.publish(EVENT_TYPE, new Entry(action, actorId, targetType, String.valueOf(targetId), before, after,
                client.ip(), client.userAgent(), MDC.get(RequestIdFilter.MDC_KEY), clock.instant()));
    }
}
