package com.kova.wallet.application;

import com.kova.identity.api.ConfirmationCodes;
import com.kova.ledger.api.Account;
import com.kova.ledger.api.InsufficientBalanceException;
import com.kova.ledger.api.Ledger;
import com.kova.ledger.api.LedgerEntries;
import com.kova.payments.api.PayoutGateway;
import com.kova.payments.api.PayoutGateway.TransferStatus;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.id.UuidV7;
import com.kova.shared.money.Money;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import com.kova.wallet.api.WalletEvents;
import com.kova.wallet.domain.Withdrawal;
import com.kova.wallet.domain.WithdrawalStatus;
import com.kova.wallet.infrastructure.WithdrawalRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The seller's wallet (SYSTEM.md §10.4). Balances come from the ledger. A withdrawal moves money from
 * Available to Processing at once (ledger), then the worker asks Paystack for the transfer; success
 * pays the bank, failure puts the money back in Available.
 */
@Service
public class WalletService {

    public static final Money MINIMUM = Money.ofNaira(1_000);
    public static final Money APPROVAL_ABOVE = Money.ofNaira(500_000);
    static final List<WithdrawalStatus> OPEN = List.of(WithdrawalStatus.AWAITING_APPROVAL, WithdrawalStatus.QUEUED,
            WithdrawalStatus.PROCESSING);

    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final WithdrawalRepository withdrawals;
    private final VendorDirectory vendors;
    private final ConfirmationCodes codes;
    private final Ledger ledger;
    private final PayoutGateway payouts;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final Clock clock;

    WalletService(WithdrawalRepository withdrawals, VendorDirectory vendors, ConfirmationCodes codes, Ledger ledger,
                  PayoutGateway payouts, Outbox outbox, AuditTrail audit, RateLimiter rateLimiter,
                  TransactionTemplate tx, Clock clock) {
        this.withdrawals = withdrawals;
        this.vendors = vendors;
        this.codes = codes;
        this.ledger = ledger;
        this.payouts = payouts;
        this.outbox = outbox;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.clock = clock;
    }

    public record Balances(Money pending, Money available, Money processing) {
    }

    public VendorSummary seller(UUID userId) {
        return vendors.findByUserId(userId)
                .orElseThrow(() -> KovaException.notFound("NO_VENDOR_PROFILE", "Create your store first."));
    }

    public Balances balances(UUID vendorId) {
        return new Balances(ledger.balance(Account.vendorPending(vendorId)), ledger.balance(Account.vendorAvailable(vendorId)),
                ledger.balance(Account.withdrawalPending(vendorId)));
    }

    @Transactional(readOnly = true)
    public List<Withdrawal> history(UUID vendorId, int limit) {
        return withdrawals.findByVendorIdOrderByCreatedAtDesc(vendorId, Limit.of(limit));
    }

    public List<Ledger.Movement> statement(UUID vendorId, int limit) {
        return ledger.statement(vendorId, limit);
    }

    /** Step 1: email a code to the seller. */
    public void sendCode(UUID userId) {
        VendorSummary vendor = seller(userId);
        requirePayoutAccount(vendor);
        codes.send(ConfirmationCodes.Action.WITHDRAWAL, userId);
    }

    /**
     * Step 2: with the code, take the money out of Available. Same idempotency key again → the same
     * withdrawal back, nothing new happens (double clicks, retries).
     */
    public Withdrawal withdraw(UUID userId, Money amount, String code, String idempotencyKey) {
        rateLimiter.check("withdraw", userId.toString());
        VendorSummary vendor = seller(userId);
        var existing = withdrawals.findByVendorIdAndIdempotencyKey(vendor.id(), idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        requirePayoutAccount(vendor);
        if (amount.isLessThan(MINIMUM)) {
            throw KovaException.unprocessable("BELOW_MINIMUM", "The minimum withdrawal is " + MINIMUM + ".");
        }
        if (withdrawals.existsByVendorIdAndStatusIn(vendor.id(), OPEN)) {
            throw KovaException.conflict("WITHDRAWAL_IN_PROGRESS", "You already have a withdrawal in progress.");
        }
        codes.verify(ConfirmationCodes.Action.WITHDRAWAL, userId, code);
        try {
            return tx.execute(s -> {
                Instant now = clock.instant();
                boolean needsApproval = amount.isGreaterThan(APPROVAL_ABOVE);
                Withdrawal w = new Withdrawal(UuidV7.generate(clock), vendor.id(), userId, idempotencyKey, amount,
                        needsApproval, vendor.recipientCode(), vendor.bankName(), vendor.accountNumberMasked(),
                        vendor.accountName(), now);
                withdrawals.saveAndFlush(w);
                ledger.post(LedgerEntries.withdrawalRequested(w.id(), vendor.id(), amount));
                publish(needsApproval ? WalletEvents.WITHDRAWAL_AWAITING_APPROVAL : WalletEvents.WITHDRAWAL_QUEUED, w, null);
                audit.record("wallet.withdrawal-requested", userId, "withdrawal", w.id(), null,
                        Map.of("amount", amount.kobo(), "account", w.accountMasked(), "needsApproval", needsApproval));
                return w;
            });
        } catch (InsufficientBalanceException e) {
            throw KovaException.unprocessable("INSUFFICIENT_FUNDS", "That's more than your available balance.");
        } catch (DataIntegrityViolationException e) {
            // two requests at once: the unique index let only one through
            return withdrawals.findByVendorIdAndIdempotencyKey(vendor.id(), idempotencyKey).orElseThrow(() ->
                    KovaException.conflict("WITHDRAWAL_IN_PROGRESS", "You already have a withdrawal in progress."));
        }
    }

    // ---- Worker: transfers ------------------------------------------------------------------------

    /** QUEUED → PROCESSING, then ask Paystack to pay. Marked first, so a crash is found by the stuck job. */
    public void startTransfer(UUID withdrawalId) {
        Boolean claimed = tx.execute(s -> {
            Withdrawal w = withdrawals.lock(withdrawalId).orElse(null);
            if (w == null || w.status() != WithdrawalStatus.QUEUED) {
                return false;
            }
            w.processing(clock.instant());
            return true;
        });
        if (Boolean.TRUE.equals(claimed)) {
            send(withdrawals.findById(withdrawalId).orElseThrow());
        }
    }

    private void send(Withdrawal w) {
        TransferStatus status = payouts.transfer(w.id().toString(), w.amount(), w.recipientCode(),
                "Kova payout " + w.id().toString().substring(0, 8));
        log.info("Transfer for withdrawal {}: {}", w.id(), status);
        apply(w.id(), status);
    }

    /** Asks Paystack how a transfer went (webhook consumer, stuck-withdrawal job). */
    public void check(UUID withdrawalId) {
        Withdrawal w = withdrawals.findById(withdrawalId).orElse(null);
        if (w == null) {
            return;
        }
        if (w.status() == WithdrawalStatus.QUEUED) {
            startTransfer(withdrawalId);
            return;
        }
        if (w.status() != WithdrawalStatus.PROCESSING && w.status() != WithdrawalStatus.SUCCEEDED) {
            return;
        }
        TransferStatus status = payouts.status(w.id().toString());
        if (status == TransferStatus.NOT_FOUND && w.status() == WithdrawalStatus.PROCESSING) {
            send(w); // marked but never sent (crash in between): send now; the reference makes it safe
            return;
        }
        apply(withdrawalId, status);
    }

    private void apply(UUID withdrawalId, TransferStatus status) {
        tx.executeWithoutResult(s -> {
            Withdrawal w = withdrawals.lock(withdrawalId).orElseThrow();
            Instant now = clock.instant();
            switch (status) {
                case SUCCESS -> {
                    if (w.status() != WithdrawalStatus.PROCESSING) {
                        return;
                    }
                    Money cost = PayoutGateway.cost(w.amount());
                    Money reserve = ledger.balance(Account.payoutReserve());
                    Money fromReserve = cost.min(reserve);
                    w.succeeded(cost, now);
                    ledger.post(LedgerEntries.withdrawalSucceeded(w.id(), w.vendorId(), w.amount(), fromReserve,
                            cost.minus(fromReserve)));
                    publish(WalletEvents.WITHDRAWAL_SUCCEEDED, w, null);
                }
                case FAILED -> {
                    if (w.status() != WithdrawalStatus.PROCESSING) {
                        return;
                    }
                    w.failed("The bank transfer failed", now);
                    ledger.post(LedgerEntries.withdrawalFailed(w.id(), w.vendorId(), w.amount()));
                    publish(WalletEvents.WITHDRAWAL_FAILED, w, w.failureReason());
                    log.warn("Withdrawal {} failed; money back in Available", w.id());
                }
                case REVERSED -> {
                    if (w.status() == WithdrawalStatus.PROCESSING) {
                        w.failed("The bank returned the transfer", now);
                        ledger.post(LedgerEntries.withdrawalFailed(w.id(), w.vendorId(), w.amount()));
                        publish(WalletEvents.WITHDRAWAL_FAILED, w, w.failureReason());
                    } else if (w.status() == WithdrawalStatus.SUCCEEDED) {
                        w.reversed(now);
                        ledger.post(LedgerEntries.withdrawalReversed(w.id(), w.vendorId(), w.amount()));
                        publish(WalletEvents.WITHDRAWAL_REVERSED, w, w.failureReason());
                        log.error("ALERT withdrawal {} was reversed after success", w.id());
                    }
                }
                case PENDING, NOT_FOUND -> {
                    // no final answer yet; the webhook or the stuck job comes back
                }
            }
        });
    }

    // ---- Admin ------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<Withdrawal> byStatus(WithdrawalStatus status) {
        return withdrawals.findByStatusOrderByCreatedAtAsc(status, Limit.of(200));
    }

    @Transactional
    public Withdrawal approve(UUID withdrawalId, UUID adminId) {
        Withdrawal w = reviewable(withdrawalId);
        w.approve(adminId, clock.instant());
        publish(WalletEvents.WITHDRAWAL_QUEUED, w, null);
        audit.record("wallet.withdrawal-approved", adminId, "withdrawal", w.id(), null, Map.of("amount", w.amount().kobo()));
        return w;
    }

    @Transactional
    public Withdrawal reject(UUID withdrawalId, UUID adminId, String reason) {
        Withdrawal w = reviewable(withdrawalId);
        w.reject(adminId, reason, clock.instant());
        ledger.post(LedgerEntries.withdrawalFailed(w.id(), w.vendorId(), w.amount()));
        publish(WalletEvents.WITHDRAWAL_REJECTED, w, reason);
        audit.record("wallet.withdrawal-rejected", adminId, "withdrawal", w.id(), null,
                Map.of("amount", w.amount().kobo(), "reason", reason));
        return w;
    }

    public List<UUID> stuck(Duration olderThan) {
        return withdrawals.stuck(clock.instant().minus(olderThan), Limit.of(100));
    }

    private Withdrawal reviewable(UUID withdrawalId) {
        Withdrawal w = withdrawals.lock(withdrawalId)
                .orElseThrow(() -> KovaException.notFound("WITHDRAWAL_NOT_FOUND", "That withdrawal does not exist."));
        if (w.status() != WithdrawalStatus.AWAITING_APPROVAL) {
            throw KovaException.conflict("NOT_AWAITING_APPROVAL", "This withdrawal is not waiting for approval.");
        }
        return w;
    }

    private static void requirePayoutAccount(VendorSummary vendor) {
        if (!vendor.payoutReady()) {
            throw KovaException.unprocessable("PAYOUT_ACCOUNT_REQUIRED", "Add your payout account first.");
        }
    }

    private void publish(String type, Withdrawal w, @Nullable String reason) {
        Map<String, Object> payload = new HashMap<>(Map.of("withdrawalId", w.id(), "vendorId", w.vendorId(),
                "amountKobo", w.amount().kobo()));
        if (reason != null) {
            payload.put("reason", reason);
        }
        outbox.publish(type, payload);
    }

}
