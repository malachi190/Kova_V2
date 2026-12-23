package com.kova.vendor.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A seller's request to be paid into another account. Decided once: PENDING → APPROVED, REJECTED or CANCELLED. */
@Entity
@Table(name = "payout_account_changes")
public class PayoutChange {

    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED }

    @Id
    private UUID id;
    private UUID vendorId;
    @Enumerated(EnumType.STRING)
    private Status status;
    private String bankCode;
    private String bankName;
    private String accountNumber;
    private @Nullable String accountName;
    private String oldBankName;
    private String oldAccount;
    private @Nullable String requestedIp;
    private Instant requestedAt;
    private @Nullable Instant decidedAt;
    private @Nullable UUID decidedBy;
    private @Nullable String rejectReason;
    @Version
    private long version;

    protected PayoutChange() {
        // for JPA
    }

    public PayoutChange(VendorProfile vendor, String bankCode, String bankName, String accountNumber,
                        @Nullable String ip, Instant now) {
        this.id = UuidV7.generate();
        this.vendorId = vendor.id();
        this.status = Status.PENDING;
        this.bankCode = bankCode;
        this.bankName = bankName;
        this.accountNumber = accountNumber;
        this.oldBankName = vendor.bankName();
        this.oldAccount = mask(vendor.accountNumber());
        this.requestedIp = ip;
        this.requestedAt = now;
    }

    public void nameChecked(String accountName) {
        this.accountName = accountName;
    }

    public void approve(UUID adminId, Instant now) {
        decide(Status.APPROVED, adminId, now);
    }

    public void reject(UUID adminId, String reason, Instant now) {
        decide(Status.REJECTED, adminId, now);
        this.rejectReason = reason;
    }

    public void cancel(UUID userId, Instant now) {
        decide(Status.CANCELLED, userId, now);
    }

    private void decide(Status to, UUID by, Instant now) {
        if (status != Status.PENDING) {
            throw new IllegalStateException("Payout change " + id + " is already " + status);
        }
        this.status = to;
        this.decidedBy = by;
        this.decidedAt = now;
    }

    public static String mask(String accountNumber) {
        return "******" + accountNumber.substring(accountNumber.length() - 4);
    }

    public UUID id() { return id; }
    public UUID vendorId() { return vendorId; }
    public Status status() { return status; }
    public String bankCode() { return bankCode; }
    public String bankName() { return bankName; }
    public String accountNumber() { return accountNumber; }
    public String accountMasked() { return mask(accountNumber); }
    public @Nullable String accountName() { return accountName; }
    public String oldBankName() { return oldBankName; }
    public String oldAccount() { return oldAccount; }
    public @Nullable String requestedIp() { return requestedIp; }
    public Instant requestedAt() { return requestedAt; }
    public @Nullable Instant decidedAt() { return decidedAt; }
    public @Nullable String rejectReason() { return rejectReason; }
}
