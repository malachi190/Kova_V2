package com.kova.wallet.api;

import com.kova.ledger.api.AccountType;
import com.kova.ledger.api.EntryType;
import com.kova.ledger.api.Ledger;
import com.kova.wallet.domain.Withdrawal;
import com.kova.wallet.domain.WithdrawalStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class WalletDtos {

    private WalletDtos() {
    }

    public record WithdrawRequest(@Min(1) @Schema(description = "Kobo; minimum ₦1,000") long amountKobo,
                                  @NotBlank @Pattern(regexp = "\\d{6}", message = "Enter the 6-digit code.") String code) {
    }

    public record RejectRequest(@NotBlank String reason) {
    }

    public record PayoutAccountView(String bankName, String accountNumber, String accountName) {
    }

    public record WithdrawalView(UUID id, long amountKobo, WithdrawalStatus status, String bankName,
                                 String accountNumber, String accountName, @Nullable Long transferCostKobo,
                                 @Nullable String failureReason, Instant createdAt, @Nullable Instant completedAt) {

        static WithdrawalView of(Withdrawal w) {
            return new WithdrawalView(w.id(), w.amount().kobo(), w.status(), w.bankName(), w.accountMasked(),
                    w.accountName(), w.transferCost(), w.failureReason(), w.createdAt(), w.completedAt());
        }
    }

    public record AdminWithdrawalView(WithdrawalView withdrawal, UUID vendorId, String storeName, UUID requestedBy) {
    }

    /**
     * Balances: {@code pending} = paid orders in escrow, {@code available} = can withdraw,
     * {@code processing} = withdrawal on its way to the bank.
     */
    public record WalletView(long pendingKobo, long availableKobo, long processingKobo, long minimumWithdrawalKobo,
                             long approvalAboveKobo, @Nullable PayoutAccountView payoutAccount,
                             List<WithdrawalView> withdrawals) {
    }

    public record MovementView(Instant at, EntryType type, String reference, AccountType balance, long changeKobo) {

        static MovementView of(Ledger.Movement m) {
            return new MovementView(m.at(), m.type(), m.reference(), m.account(), m.changeKobo());
        }
    }

    public record Statement(List<MovementView> items) {
    }
}
