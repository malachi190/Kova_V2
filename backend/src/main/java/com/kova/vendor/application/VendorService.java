package com.kova.vendor.application;

import com.kova.identity.api.UserDirectory;
import com.kova.identity.api.UserDirectory.UserSummary;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.crypto.FieldEncryptor;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.vendor.application.BankingProvider.Bank;
import com.kova.vendor.application.KycProvider.BvnCheck;
import com.kova.vendor.application.KycProvider.Result;
import com.kova.vendor.domain.BankStatus;
import com.kova.vendor.domain.KycStatus;
import com.kova.vendor.domain.NameMatcher;
import com.kova.vendor.domain.VendorProfile;
import com.kova.vendor.infrastructure.VendorProfileRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vendor onboarding (SYSTEM.md §8.3): store profile → verified phone → BVN check → payout bank account.
 * <p>
 * The BVN check runs in the <b>worker</b>: submitting stores the encrypted BVN, sets KYC to PENDING and
 * writes a {@code vendor.kyc-submitted} event in the same transaction. The worker calls the provider and
 * records VERIFIED or REJECTED. A slow or failing provider never blocks an HTTP request, and a failed
 * call is retried by the queue. The bank check is quick and the vendor waits for its answer, so it runs
 * in the request.
 */
@Service
public class VendorService {

    public static final String KYC_SUBMITTED = "vendor.kyc-submitted";
    public static final String KYC_VERIFIED = "vendor.kyc-verified";
    public static final String KYC_REJECTED = "vendor.kyc-rejected";
    static final String BVN_CONTEXT = "vendor.bvn";
    private static final int MIN_AGE = 18;

    private static final Logger log = LoggerFactory.getLogger(VendorService.class);

    private final VendorProfileRepository profiles;
    private final UserDirectory userDirectory;
    private final KycProvider kyc;
    private final BankingProvider banking;
    private final FieldEncryptor encryptor;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public VendorService(VendorProfileRepository profiles, UserDirectory userDirectory, KycProvider kyc,
                         BankingProvider banking, FieldEncryptor encryptor, Outbox outbox, AuditTrail audit,
                         RateLimiter rateLimiter, Clock clock) {
        this.profiles = profiles;
        this.userDirectory = userDirectory;
        this.kyc = kyc;
        this.banking = banking;
        this.encryptor = encryptor;
        this.outbox = outbox;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    // ---- Profile --------------------------------------------------------------------------------

    @Transactional
    public VendorProfile createProfile(UUID userId, String storeName, String firstName, @Nullable String middleName,
                                       String lastName) {
        if (profiles.findByUserId(userId).isPresent()) {
            throw KovaException.conflict("PROFILE_EXISTS", "You already have a store.");
        }
        String store = storeName.trim();
        ensureStoreNameFree(store, null);
        return profiles.save(new VendorProfile(userId, store, firstName.trim(), blankToNull(middleName),
                lastName.trim(), clock.instant()));
    }

    @Transactional
    public VendorProfile updateProfile(UUID userId, @Nullable String storeName, @Nullable String firstName,
                                       @Nullable String middleName, @Nullable String lastName) {
        VendorProfile profile = load(userId);
        Instant now = clock.instant();
        if (storeName != null && !storeName.trim().equals(profile.storeName())) {
            ensureStoreNameFree(storeName.trim(), profile.id());
            profile.rename(storeName.trim(), now);
        }
        if (firstName != null || middleName != null || lastName != null) {
            if (!profile.canChangeLegalName()) {
                throw KovaException.conflict("LEGAL_NAME_LOCKED", "Your legal name is locked once KYC is submitted.");
            }
            profile.changeLegalName(
                    firstName != null ? firstName.trim() : profile.firstName(),
                    middleName != null ? blankToNull(middleName) : profile.middleName(),
                    lastName != null ? lastName.trim() : profile.lastName(), now);
        }
        return profile;
    }

    @Transactional(readOnly = true)
    public VendorProfile get(UUID userId) {
        return load(userId);
    }

    // ---- KYC ------------------------------------------------------------------------------------

    @Transactional
    public VendorProfile submitKyc(UUID userId, String bvn, LocalDate dateOfBirth) {
        rateLimiter.check("kyc-submit", userId.toString());
        VendorProfile profile = load(userId);
        if (!profile.canSubmitKyc()) {
            throw KovaException.conflict("KYC_IN_PROGRESS_OR_DONE",
                    "KYC is " + profile.kycStatus().name().toLowerCase() + ".");
        }
        if (Period.between(dateOfBirth, LocalDate.now(clock)).getYears() < MIN_AGE) {
            throw KovaException.unprocessable("TOO_YOUNG", "You must be at least " + MIN_AGE + " to sell on Kova.");
        }
        Instant now = clock.instant();
        profile.submitKyc(encryptor.encrypt(BVN_CONTEXT, bvn), bvn.substring(bvn.length() - 4), dateOfBirth, now);
        outbox.publish(KYC_SUBMITTED, Map.of("vendorId", profile.id()));
        audit.record("vendor.kyc-submitted", "vendor", profile.id(), null, Map.of("bvnLast4", profile.bvnLast4()));
        return profile;
    }

    /**
     * Worker side of the BVN check. Runs inside the consumer's transaction; a
     * {@link KycProviderUnavailableException} rolls it back and the message is retried.
     */
    @Transactional
    public void processKyc(UUID vendorId) {
        VendorProfile profile = profiles.findById(vendorId).orElse(null);
        if (profile == null || profile.kycStatus() != KycStatus.PENDING) {
            log.info("KYC check for {} skipped: not pending", vendorId);
            return;
        }
        String bvn = encryptor.decrypt(BVN_CONTEXT, profile.bvnEncrypted());
        Result result = kyc.verifyBvn(new BvnCheck(bvn, profile.firstName(), profile.middleName(), profile.lastName(),
                profile.dateOfBirth()));
        Instant now = clock.instant();

        String reason = switch (result.outcome()) {
            case MATCH -> null;
            case NO_MATCH -> "Your name or date of birth does not match your BVN record.";
            case NOT_FOUND -> "We could not find that BVN.";
        };
        String email = user(profile.userId()).email();
        Map<String, Object> event = new HashMap<>(Map.of("vendorId", profile.id(), "userId", profile.userId(),
                "email", email, "storeName", profile.storeName()));
        if (reason == null) {
            profile.kycVerified(kyc.name(), result.reference(), now);
            outbox.publish(KYC_VERIFIED, event);
        } else {
            profile.kycRejected(kyc.name(), result.reference(), reason, now);
            event.put("reason", reason);
            outbox.publish(KYC_REJECTED, event);
        }
        audit.record("vendor.kyc-" + (reason == null ? "verified" : "rejected"), null, "vendor", profile.id(),
                Map.of("kycStatus", KycStatus.PENDING),
                Map.of("kycStatus", profile.kycStatus(), "provider", kyc.name(), "outcome", result.outcome()));
        log.info("KYC for vendor {}: {}", profile.id(), profile.kycStatus());
    }

    // ---- Bank account ---------------------------------------------------------------------------

    @Transactional
    public VendorProfile setBankAccount(UUID userId, String bankCode, String accountNumber) {
        rateLimiter.check("bank-set", userId.toString());
        VendorProfile profile = load(userId);
        if (profile.kycStatus() != KycStatus.VERIFIED) {
            throw KovaException.unprocessable("KYC_REQUIRED", "Complete KYC before adding a bank account.");
        }
        if (profile.bankStatus() == BankStatus.VERIFIED) {
            // Changing the payout account is a classic takeover move: see PayoutChangeService.
            throw KovaException.conflict("BANK_ACCOUNT_SET", "Your payout account is already set. Change it from your store settings.");
        }
        Bank bank = bank(bankCode);

        profile.startBankCheck(bank.code(), bank.name(), accountNumber, clock.instant());
        profiles.flush(); // the simulator reads the pending row; a real provider ignores it

        String accountName = checkedAccountName(profile, bank, accountNumber);
        String recipient = banking.createTransferRecipient(accountName, bank.code(), accountNumber);
        profile.bankVerified(accountName, recipient, clock.instant());
        audit.record("vendor.bank-account-set", "vendor", profile.id(), null,
                Map.of("bank", bank.name(), "account", mask(accountNumber), "accountName", accountName));
        return profile;
    }

    Bank bank(String bankCode) {
        return banking.banks().stream().filter(b -> b.code().equals(bankCode)).findFirst()
                .orElseThrow(() -> KovaException.badRequest("UNKNOWN_BANK", "Choose a bank from the list."));
    }

    /** The account's name at the bank; refused unless it matches the seller's verified name. */
    String checkedAccountName(VendorProfile profile, Bank bank, String accountNumber) {
        String accountName = banking.resolveAccountName(bank.code(), accountNumber)
                .orElseThrow(() -> KovaException.unprocessable("ACCOUNT_NOT_FOUND",
                        "We could not find that account at " + bank.name() + "."));
        if (!NameMatcher.matches(accountName, profile.firstName(), profile.lastName(), profile.middleName())) {
            throw KovaException.unprocessable("ACCOUNT_NAME_MISMATCH",
                    "The account is in the name \"" + accountName + "\", which does not match your verified name.");
        }
        return accountName;
    }

    public java.util.List<Bank> banks() {
        return banking.banks();
    }

    /** One more completed order (consumer of {@code order.completed}; the queue dedups redeliveries). */
    @Transactional
    public void orderCompleted(UUID vendorId) {
        profiles.findById(vendorId).ifPresent(p -> p.orderCompleted(clock.instant()));
    }

    // ---- helpers --------------------------------------------------------------------------------

    private VendorProfile load(UUID userId) {
        return profiles.findByUserId(userId)
                .orElseThrow(() -> KovaException.notFound("NO_VENDOR_PROFILE", "Create your store first."));
    }

    private UserSummary user(UUID userId) {
        return userDirectory.find(userId).orElseThrow(() -> new IllegalStateException("No user " + userId));
    }

    private void ensureStoreNameFree(String storeName, @Nullable UUID exceptId) {
        profiles.findByStoreNameIgnoreCase(storeName)
                .filter(p -> !p.id().equals(exceptId))
                .ifPresent(p -> {
                    throw KovaException.conflict("STORE_NAME_TAKEN", "That store name is taken.");
                });
    }

    static String mask(String accountNumber) {
        return "******" + accountNumber.substring(accountNumber.length() - 4);
    }

    private static @Nullable String blankToNull(@Nullable String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
