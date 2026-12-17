package com.kova.wallet.domain;

import com.kova.shared.money.Money;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "withdrawals")
public class Withdrawal {

    @Id
    private UUID id;
    private UUID vendorId;
    private UUID requestedBy;
    private String idempotencyKey;
    private long amount;
    @Enumerated(EnumType.STRING)
    private WithdrawalStatus status;
    private String recipientCode;
    private String bankName;
    private String accountMasked;
    private String accountName;
    private @Nullable Long transferCost;
    private @Nullable String failureReason;
    private @Nullable UUID reviewedBy;
    private @Nullable Instant reviewedAt;
    private @Nullable Instant processingAt;
    private @Nullable Instant completedAt;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;

    protected Withdrawal() {
        // for JPA
    }

    public Withdrawal(UUID id, UUID vendorId, UUID requestedBy, String idempotencyKey, Money amount, boolean needsApproval,
                      String recipientCode, String bankName, String accountMasked, String accountName, Instant now) {
        this.id = id;
        this.vendorId = vendorId;
        this.requestedBy = requestedBy;
        this.idempotencyKey = idempotencyKey;
        this.amount = amount.kobo();
        this.status = needsApproval ? WithdrawalStatus.AWAITING_APPROVAL : WithdrawalStatus.QUEUED;
        this.recipientCode = recipientCode;
        this.bankName = bankName;
        this.accountMasked = accountMasked;
        this.accountName = accountName;
        this.createdAt = now;
        this.updatedAt = now;
    }

    private void move(WithdrawalStatus from, WithdrawalStatus to, Instant now) {
        if (status != from) {
            throw new IllegalStateException("Withdrawal " + id + " is " + status + ", not " + from);
        }
        status = to;
        updatedAt = now;
    }

    public void approve(UUID adminId, Instant now) {
        move(WithdrawalStatus.AWAITING_APPROVAL, WithdrawalStatus.QUEUED, now);
        reviewedBy = adminId;
        reviewedAt = now;
    }

    public void reject(UUID adminId, String reason, Instant now) {
        move(WithdrawalStatus.AWAITING_APPROVAL, WithdrawalStatus.REJECTED, now);
        reviewedBy = adminId;
        reviewedAt = now;
        failureReason = reason;
        completedAt = now;
    }

    public void processing(Instant now) {
        move(WithdrawalStatus.QUEUED, WithdrawalStatus.PROCESSING, now);
        processingAt = now;
    }

    public void succeeded(Money cost, Instant now) {
        move(WithdrawalStatus.PROCESSING, WithdrawalStatus.SUCCEEDED, now);
        transferCost = cost.kobo();
        completedAt = now;
    }

    public void failed(String reason, Instant now) {
        move(WithdrawalStatus.PROCESSING, WithdrawalStatus.FAILED, now);
        failureReason = reason;
        completedAt = now;
    }

    public void reversed(Instant now) {
        move(WithdrawalStatus.SUCCEEDED, WithdrawalStatus.REVERSED, now);
        failureReason = "The bank returned the transfer";
    }

    public UUID id() { return id; }
    public UUID vendorId() { return vendorId; }
    public UUID requestedBy() { return requestedBy; }
    public Money amount() { return Money.ofKobo(amount); }
    public WithdrawalStatus status() { return status; }
    public String recipientCode() { return recipientCode; }
    public String bankName() { return bankName; }
    public String accountMasked() { return accountMasked; }
    public String accountName() { return accountName; }
    public @Nullable Long transferCost() { return transferCost; }
    public @Nullable String failureReason() { return failureReason; }
    public @Nullable Instant reviewedAt() { return reviewedAt; }
    public @Nullable Instant processingAt() { return processingAt; }
    public @Nullable Instant completedAt() { return completedAt; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
