package com.kova.vendor.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A seller's store and the checks that let them sell and get paid. */
@Entity
@Table(name = "vendor_profiles")
public class VendorProfile {

    @Id
    private UUID id;
    private UUID userId;
    private String storeName;
    private String firstName;
    private @Nullable String middleName;
    private String lastName;

    @Enumerated(EnumType.STRING)
    private KycStatus kycStatus;
    private @Nullable String kycProvider;
    private @Nullable String kycReference;
    private @Nullable String kycFailureReason;
    private @Nullable Instant kycSubmittedAt;
    private @Nullable Instant kycVerifiedAt;
    private @Nullable String bvnEncrypted;
    private @Nullable String bvnLast4;
    private @Nullable LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    private BankStatus bankStatus;
    private @Nullable String bankCode;
    private @Nullable String bankName;
    private @Nullable String accountNumber;
    private @Nullable String accountName;
    private @Nullable String recipientCode;
    private @Nullable Instant bankVerifiedAt;

    @Enumerated(EnumType.STRING)
    private VendorTier tier;
    private int completedOrders;

    private Instant createdAt;
    private Instant updatedAt;

    @Version
    private long version;

    protected VendorProfile() {
        // for JPA
    }

    public VendorProfile(UUID userId, String storeName, String firstName, @Nullable String middleName,
                         String lastName, Instant now) {
        this.id = UuidV7.generate();
        this.userId = userId;
        this.storeName = storeName;
        this.firstName = firstName;
        this.middleName = middleName;
        this.lastName = lastName;
        this.kycStatus = KycStatus.UNVERIFIED;
        this.bankStatus = BankStatus.NONE;
        this.tier = VendorTier.NEW;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void rename(String storeName, Instant now) {
        this.storeName = storeName;
        this.updatedAt = now;
    }

    /** Legal names can change only until KYC is under way: after that they are what was verified. */
    public void changeLegalName(String firstName, @Nullable String middleName, String lastName, Instant now) {
        if (!canChangeLegalName()) {
            throw new IllegalStateException("Legal name is locked once KYC is submitted");
        }
        this.firstName = firstName;
        this.middleName = middleName;
        this.lastName = lastName;
        this.updatedAt = now;
    }

    public boolean canChangeLegalName() {
        return kycStatus == KycStatus.UNVERIFIED || kycStatus == KycStatus.REJECTED;
    }

    public boolean canSubmitKyc() {
        return kycStatus == KycStatus.UNVERIFIED || kycStatus == KycStatus.REJECTED;
    }

    public void submitKyc(String bvnEncrypted, String bvnLast4, LocalDate dateOfBirth, Instant now) {
        if (!canSubmitKyc()) {
            throw new IllegalStateException("KYC cannot be submitted in status " + kycStatus);
        }
        this.bvnEncrypted = bvnEncrypted;
        this.bvnLast4 = bvnLast4;
        this.dateOfBirth = dateOfBirth;
        this.kycStatus = KycStatus.PENDING;
        this.kycFailureReason = null;
        this.kycReference = null;
        this.kycSubmittedAt = now;
        this.updatedAt = now;
    }

    public void kycVerified(String provider, String reference, Instant now) {
        requirePending();
        this.kycStatus = KycStatus.VERIFIED;
        this.kycProvider = provider;
        this.kycReference = reference;
        this.kycVerifiedAt = now;
        this.updatedAt = now;
    }

    public void kycRejected(String provider, @Nullable String reference, String reason, Instant now) {
        requirePending();
        this.kycStatus = KycStatus.REJECTED;
        this.kycProvider = provider;
        this.kycReference = reference;
        this.kycFailureReason = reason;
        this.updatedAt = now;
    }

    private void requirePending() {
        if (kycStatus != KycStatus.PENDING) {
            throw new IllegalStateException("KYC is not pending: " + kycStatus);
        }
    }

    /** Recorded before asking the bank, then either verified or rolled back with the request. */
    public void startBankCheck(String bankCode, String bankName, String accountNumber, Instant now) {
        if (kycStatus != KycStatus.VERIFIED) {
            throw new IllegalStateException("KYC must be verified first");
        }
        this.bankStatus = BankStatus.PENDING;
        this.bankCode = bankCode;
        this.bankName = bankName;
        this.accountNumber = accountNumber;
        this.accountName = null;
        this.recipientCode = null;
        this.bankVerifiedAt = null;
        this.updatedAt = now;
    }

    public void bankVerified(String accountName, String recipientCode, Instant now) {
        if (bankStatus != BankStatus.PENDING) {
            throw new IllegalStateException("No bank check in progress");
        }
        this.bankStatus = BankStatus.VERIFIED;
        this.accountName = accountName;
        this.recipientCode = recipientCode;
        this.bankVerifiedAt = now;
        this.updatedAt = now;
    }

    /** An admin approved another account: used for withdrawals from now on. */
    public void changePayoutAccount(PayoutChange change, String recipientCode, Instant now) {
        if (bankStatus != BankStatus.VERIFIED || change.status() != PayoutChange.Status.APPROVED) {
            throw new IllegalStateException("Only an approved change replaces a verified account");
        }
        this.bankCode = change.bankCode();
        this.bankName = change.bankName();
        this.accountNumber = change.accountNumber();
        this.accountName = change.accountName();
        this.recipientCode = recipientCode;
        this.bankVerifiedAt = now;
        this.updatedAt = now;
    }

    /** Can create listings (Phase 2+). */
    public boolean canSell() {
        return kycStatus == KycStatus.VERIFIED;
    }

    public UUID id() { return id; }
    public UUID userId() { return userId; }
    public String storeName() { return storeName; }
    public String firstName() { return firstName; }
    public @Nullable String middleName() { return middleName; }
    public String lastName() { return lastName; }
    public KycStatus kycStatus() { return kycStatus; }
    public @Nullable String kycFailureReason() { return kycFailureReason; }
    public @Nullable Instant kycSubmittedAt() { return kycSubmittedAt; }
    public @Nullable Instant kycVerifiedAt() { return kycVerifiedAt; }
    public @Nullable String bvnEncrypted() { return bvnEncrypted; }
    public @Nullable String bvnLast4() { return bvnLast4; }
    public @Nullable LocalDate dateOfBirth() { return dateOfBirth; }
    public BankStatus bankStatus() { return bankStatus; }
    public @Nullable String bankCode() { return bankCode; }
    public @Nullable String bankName() { return bankName; }
    public @Nullable String accountNumber() { return accountNumber; }
    public @Nullable String accountName() { return accountName; }
    public @Nullable String recipientCode() { return recipientCode; }
    public @Nullable Instant bankVerifiedAt() { return bankVerifiedAt; }
    public VendorTier tier() { return tier; }
    public int completedOrders() { return completedOrders; }
    public Instant createdAt() { return createdAt; }

    /** Tier NEW ends after this many completed orders (SYSTEM.md §11.2). */
    public static final int NEW_TIER_ORDERS = 5;

    public void orderCompleted(Instant now) {
        completedOrders++;
        if (tier == VendorTier.NEW && completedOrders >= NEW_TIER_ORDERS) {
            tier = VendorTier.STANDARD;
        }
        updatedAt = now;
    }
}
