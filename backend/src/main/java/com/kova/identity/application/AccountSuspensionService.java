package com.kova.identity.application;

import com.kova.identity.api.AccountSuspensions;
import com.kova.identity.api.IdentityEvents;
import com.kova.identity.domain.Role;
import com.kova.identity.domain.User;
import com.kova.identity.infrastructure.UserRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountSuspensionService implements AccountSuspensions {

    private final UserRepository users;
    private final TokenService tokens;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final Clock clock;

    AccountSuspensionService(UserRepository users, TokenService tokens, Outbox outbox, AuditTrail audit, Clock clock) {
        this.users = users;
        this.tokens = tokens;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void suspend(UUID userId, String reason) {
        User user = get(userId);
        if (user.has(Role.ADMIN)) {
            throw KovaException.unprocessable("CANNOT_SUSPEND", "Admin accounts can't be suspended here.");
        }
        if (!user.isActive()) {
            throw KovaException.conflict("ALREADY_SUSPENDED", "That account is already suspended.");
        }
        user.suspend(reason, clock.instant());
        users.flush(); // the bulk update below would otherwise run first
        tokens.revokeAll(userId, "USER_DISABLED");
        audit.record("identity.suspended", "user", userId, null, Map.of("reason", reason));
        outbox.publish(IdentityEvents.SUSPENDED, Map.of("userId", userId, "reason", reason));
    }

    @Override
    @Transactional
    public void reinstate(UUID userId) {
        User user = get(userId);
        if (user.isActive()) {
            throw KovaException.conflict("NOT_SUSPENDED", "That account isn't suspended.");
        }
        user.reinstate(clock.instant());
        audit.record("identity.reinstated", "user", userId, null, null);
        outbox.publish(IdentityEvents.REINSTATED, Map.of("userId", userId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Suspension> current(int limit) {
        return users.findBySuspendedAtIsNotNullOrderBySuspendedAtDesc(Limit.of(limit)).stream()
                .map(u -> new Suspension(u.id(), u.suspendedAt(), u.suspendedReason())).toList();
    }

    private User get(UUID userId) {
        return users.findById(userId).orElseThrow(() -> KovaException.notFound("USER_NOT_FOUND", "That account does not exist."));
    }
}
