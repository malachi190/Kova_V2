package com.kova.wallet.api;

import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.money.Money;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import com.kova.wallet.api.WalletDtos.PayoutAccountView;
import com.kova.wallet.api.WalletDtos.Statement;
import com.kova.wallet.api.WalletDtos.WalletView;
import com.kova.wallet.api.WalletDtos.WithdrawRequest;
import com.kova.wallet.api.WalletDtos.WithdrawalView;
import com.kova.wallet.application.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/vendor/wallet")
@SecurityRequirement(name = "bearer")
@Tag(name = "Seller wallet", description = "Balances and withdrawals to your payout account.")
class WalletController {

    private final WalletService wallet;

    WalletController(WalletService wallet) {
        this.wallet = wallet;
    }

    @GetMapping
    @Operation(summary = "Balances, payout account and recent withdrawals.")
    WalletView get() {
        VendorSummary vendor = wallet.seller(CurrentUser.id());
        WalletService.Balances b = wallet.balances(vendor.id());
        PayoutAccountView account = vendor.payoutReady()
                ? new PayoutAccountView(vendor.bankName(), vendor.accountNumberMasked(), vendor.accountName()) : null;
        return new WalletView(b.pending().kobo(), b.available().kobo(), b.processing().kobo(),
                WalletService.MINIMUM.kobo(), WalletService.APPROVAL_ABOVE.kobo(), account,
                wallet.history(vendor.id(), 50).stream().map(WithdrawalView::of).toList());
    }

    @GetMapping("/statement")
    @Operation(summary = "Every change to your balances, newest first.")
    Statement statement() {
        return new Statement(wallet.statement(wallet.seller(CurrentUser.id()).id(), 100).stream()
                .map(WalletDtos.MovementView::of).toList());
    }

    @PostMapping("/withdrawals/code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Email a code to confirm a withdrawal.")
    void sendCode() {
        wallet.sendCode(CurrentUser.id());
    }

    @PostMapping("/withdrawals")
    @Operation(summary = "Withdraw to your payout account. Send a fresh Idempotency-Key per withdrawal; repeats return the same one.")
    WithdrawalView withdraw(@Valid @RequestBody WithdrawRequest request,
                            @Parameter(description = "Unique per withdrawal, e.g. a UUID") @RequestHeader("Idempotency-Key") String key) {
        if (key.isBlank() || key.length() > 100) {
            throw KovaException.badRequest("BAD_IDEMPOTENCY_KEY", "Idempotency-Key must be 1 to 100 characters.");
        }
        return WithdrawalView.of(wallet.withdraw(CurrentUser.id(), Money.ofKobo(request.amountKobo()), request.code(), key));
    }
}
