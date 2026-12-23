package com.kova.vendor.api;

import com.kova.vendor.domain.BankStatus;
import com.kova.vendor.domain.KycStatus;
import com.kova.vendor.domain.PayoutChange;
import com.kova.vendor.domain.VendorProfile;
import com.kova.vendor.domain.VendorTier;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class VendorDtos {

    private VendorDtos() {
    }

    static final String NAME = "^[\\p{L}][\\p{L} .'-]*$";

    public record CreateProfileRequest(
            @NotBlank @Size(min = 3, max = 60) String storeName,
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME, message = "Letters only.") String firstName,
            @Nullable @Size(max = 60) @Pattern(regexp = "^$|" + NAME, message = "Letters only.") String middleName,
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME, message = "Letters only.") String lastName) {
    }

    /** Only the fields sent are changed. */
    public record UpdateProfileRequest(
            @Nullable @Size(min = 3, max = 60) String storeName,
            @Nullable @Size(min = 1, max = 60) @Pattern(regexp = NAME, message = "Letters only.") String firstName,
            @Nullable @Size(max = 60) @Pattern(regexp = "^$|" + NAME, message = "Letters only.") String middleName,
            @Nullable @Size(min = 1, max = 60) @Pattern(regexp = NAME, message = "Letters only.") String lastName) {
    }

    public record KycRequest(
            @NotBlank @Pattern(regexp = "\\d{11}", message = "A BVN is 11 digits.") String bvn,
            @NotNull @Past @Schema(example = "1990-05-17") LocalDate dateOfBirth) {
    }

    public record BankAccountRequest(
            @NotBlank @Size(max = 10) String bankCode,
            @NotBlank @Pattern(regexp = "\\d{10}", message = "Account numbers are 10 digits.") String accountNumber) {
    }

    public record PayoutChangeRequest(
            @NotBlank @Size(max = 10) String bankCode,
            @NotBlank @Pattern(regexp = "\\d{10}", message = "Account numbers are 10 digits.") String accountNumber,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "Codes are 6 digits.") String code) {
    }

    /** A request to change the payout account. The current account is used until it is APPROVED. */
    public record PayoutChangeView(UUID id, PayoutChange.Status status, String bankName, String accountNumber,
                                   @Nullable String accountName, Instant requestedAt, @Nullable Instant decidedAt,
                                   @Nullable String rejectReason) {

        static PayoutChangeView of(PayoutChange c) {
            return new PayoutChangeView(c.id(), c.status(), c.bankName(), c.accountMasked(), c.accountName(),
                    c.requestedAt(), c.decidedAt(), c.rejectReason());
        }
    }

    public record AdminPayoutChangeView(PayoutChangeView change, UUID vendorId, String storeName, String legalName,
                                        @Nullable String email, String oldBankName, String oldAccount,
                                        @Nullable String requestedIp) {
    }

    public record RejectChangeRequest(@NotBlank @Size(max = 300) String reason) {
    }

    public record BankResponse(String code, String name) {
    }

    public record KycView(KycStatus status, @Nullable String bvnLast4, @Nullable String failureReason,
                          @Nullable Instant submittedAt, @Nullable Instant verifiedAt) {
    }

    public record BankAccountView(BankStatus status, @Nullable String bankCode, @Nullable String bankName,
                                  @Nullable String accountNumber, @Nullable String accountName,
                                  @Nullable Instant verifiedAt,
                                  @Nullable @Schema(description = "The last request to change it") PayoutChangeView lastChange) {
    }

    public record ProfileResponse(UUID id, String storeName, String firstName, @Nullable String middleName,
                                  String lastName, VendorTier tier, KycView kyc, BankAccountView bankAccount,
                                  @Schema(description = "KYC verified: may create listings") boolean canSell) {

        static ProfileResponse of(VendorProfile p, @Nullable PayoutChange lastChange) {
            String account = p.accountNumber() == null ? null
                    : "******" + p.accountNumber().substring(p.accountNumber().length() - 4);
            return new ProfileResponse(p.id(), p.storeName(), p.firstName(), p.middleName(), p.lastName(), p.tier(),
                    new KycView(p.kycStatus(), p.bvnLast4(), p.kycFailureReason(), p.kycSubmittedAt(), p.kycVerifiedAt()),
                    new BankAccountView(p.bankStatus(), p.bankCode(), p.bankName(), account, p.accountName(),
                            p.bankVerifiedAt(), lastChange == null ? null : PayoutChangeView.of(lastChange)),
                    p.canSell());
        }
    }
}
