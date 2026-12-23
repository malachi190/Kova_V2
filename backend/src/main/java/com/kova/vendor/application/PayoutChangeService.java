package com.kova.vendor.application;

import com.kova.identity.api.ConfirmationCodes;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.shared.web.ClientInfo;
import com.kova.vendor.api.VendorEvents;
import com.kova.vendor.application.BankingProvider.Bank;
import com.kova.vendor.domain.BankStatus;
import com.kova.vendor.domain.PayoutChange;
import com.kova.vendor.domain.PayoutChange.Status;
import com.kova.vendor.domain.VendorProfile;
import com.kova.vendor.infrastructure.PayoutChangeRepository;
import com.kova.vendor.infrastructure.VendorProfileRepository;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changing where a seller is paid (SYSTEM.md §8.3, owner decision 2026-12-18). Someone who gets into an account
 * would try this first, so it takes three things: a code sent to the seller's email, an account in the seller's
 * verified name, and an admin's approval. The owner is emailed at each step. Until it is approved, withdrawals
 * keep going to the old account; a withdrawal already asked for keeps the account it was made with.
 */
@Service
public class PayoutChangeService {

    private static final Logger log = LoggerFactory.getLogger(PayoutChangeService.class);

    private final PayoutChangeRepository changes;
    private final VendorProfileRepository profiles;
    private final VendorService vendors;
    private final BankingProvider banking;
    private final ConfirmationCodes codes;
    private final RateLimiter rateLimiter;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final Clock clock;

    PayoutChangeService(PayoutChangeRepository changes, VendorProfileRepository profiles, VendorService vendors,
                        BankingProvider banking, ConfirmationCodes codes, RateLimiter rateLimiter, Outbox outbox,
                        AuditTrail audit, Clock clock) {
        this.changes = changes;
        this.profiles = profiles;
        this.vendors = vendors;
        this.banking = banking;
        this.codes = codes;
        this.rateLimiter = rateLimiter;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** Step 1: email a code to the seller. */
    public void sendCode(UUID userId) {
        requireCanAsk(vendors.get(userId));
        codes.send(ConfirmationCodes.Action.PAYOUT_CHANGE, userId);
    }

    /** Step 2: the new account and the code. The name is checked first, so a typo doesn't use up the code. */
    @Transactional
    public PayoutChange request(UUID userId, String bankCode, String accountNumber, String code) {
        rateLimiter.check("bank-set", userId.toString());
        VendorProfile profile = vendors.get(userId);
        requireCanAsk(profile);
        Bank bank = vendors.bank(bankCode);
        if (bank.code().equals(profile.bankCode()) && accountNumber.equals(profile.accountNumber())) {
            throw KovaException.unprocessable("SAME_ACCOUNT", "That's already your payout account.");
        }
        PayoutChange change = changes.saveAndFlush(new PayoutChange(profile, bank.code(), bank.name(), accountNumber,
                ClientInfo.current().ip(), clock.instant())); // the simulator reads the pending row; a real provider ignores it
        change.nameChecked(vendors.checkedAccountName(profile, bank, accountNumber));
        codes.verify(ConfirmationCodes.Action.PAYOUT_CHANGE, userId, code);
        publish(VendorEvents.PAYOUT_CHANGE_REQUESTED, change, profile);
        audit.record("vendor.payout-change-requested", "vendor", profile.id(),
                Map.of("bank", change.oldBankName(), "account", change.oldAccount()),
                Map.of("bank", change.bankName(), "account", change.accountMasked(), "accountName", change.accountName()));
        return change;
    }

    /** The seller changes their mind, or didn't ask for it. */
    @Transactional
    public void cancel(UUID userId) {
        VendorProfile profile = vendors.get(userId);
        PayoutChange change = changes.lockPending(profile.id())
                .orElseThrow(() -> KovaException.conflict("NO_PENDING_CHANGE", "There is no change waiting for review."));
        change.cancel(userId, clock.instant());
        audit.record("vendor.payout-change-cancelled", "vendor", profile.id(), null, Map.of("change", change.id()));
    }

    /** What the seller's settings page shows: the last request, if any. */
    @Transactional(readOnly = true)
    public Optional<PayoutChange> latest(UUID vendorId) {
        return changes.findFirstByVendorIdOrderByRequestedAtDesc(vendorId);
    }

    // ---- Admin ------------------------------------------------------------------------------------

    public record Review(PayoutChange change, VendorProfile vendor) {
    }

    /** Waiting ones oldest first, or the last 100 decided. */
    @Transactional(readOnly = true)
    public List<Review> list(boolean decided) {
        List<PayoutChange> found = decided ? changes.findByStatusNotOrderByRequestedAtDesc(Status.PENDING, Limit.of(100))
                : changes.findByStatusOrderByRequestedAt(Status.PENDING, Limit.of(200));
        return found.stream().map(c -> new Review(c, profiles.findById(c.vendorId()).orElseThrow())).toList();
    }

    @Transactional
    public Review approve(UUID id, UUID adminId) {
        PayoutChange change = pending(id);
        VendorProfile profile = profiles.findById(change.vendorId()).orElseThrow();
        String recipient = banking.createTransferRecipient(change.accountName(), change.bankCode(), change.accountNumber());
        change.approve(adminId, clock.instant());
        profile.changePayoutAccount(change, recipient, clock.instant());
        publish(VendorEvents.PAYOUT_CHANGE_APPROVED, change, profile);
        audit.record("vendor.payout-change-approved", adminId, "vendor", profile.id(),
                Map.of("bank", change.oldBankName(), "account", change.oldAccount()),
                Map.of("bank", change.bankName(), "account", change.accountMasked()));
        log.info("Payout account of vendor {} changed", profile.id());
        return new Review(change, profile);
    }

    @Transactional
    public Review reject(UUID id, UUID adminId, String reason) {
        PayoutChange change = pending(id);
        VendorProfile profile = profiles.findById(change.vendorId()).orElseThrow();
        change.reject(adminId, reason.trim(), clock.instant());
        publish(VendorEvents.PAYOUT_CHANGE_REJECTED, change, profile);
        audit.record("vendor.payout-change-rejected", adminId, "vendor", profile.id(), null,
                Map.of("change", change.id(), "reason", reason.trim()));
        return new Review(change, profile);
    }

    // ---- helpers ----------------------------------------------------------------------------------

    private void requireCanAsk(VendorProfile profile) {
        if (profile.bankStatus() != BankStatus.VERIFIED) {
            throw KovaException.unprocessable("NO_BANK_ACCOUNT", "Add your payout account first.");
        }
        if (changes.existsByVendorIdAndStatus(profile.id(), Status.PENDING)) {
            throw KovaException.conflict("CHANGE_PENDING", "You already have a change waiting for review.");
        }
    }

    private PayoutChange pending(UUID id) {
        return changes.lock(id).filter(c -> c.status() == Status.PENDING)
                .orElseThrow(() -> KovaException.conflict("NOT_PENDING", "This change has already been decided or cancelled."));
    }

    private void publish(String type, PayoutChange c, VendorProfile p) {
        Map<String, Object> event = new HashMap<>(Map.of("changeId", c.id(), "vendorId", p.id(), "userId", p.userId(),
                "bankName", c.bankName(), "account", c.accountMasked(), "oldBankName", c.oldBankName(),
                "oldAccount", c.oldAccount()));
        if (c.rejectReason() != null) {
            event.put("reason", c.rejectReason());
        }
        outbox.publish(type, event);
    }
}
