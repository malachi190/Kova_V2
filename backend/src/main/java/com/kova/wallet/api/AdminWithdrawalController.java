package com.kova.wallet.api;

import com.kova.shared.security.CurrentUser;
import com.kova.vendor.api.VendorDirectory;
import com.kova.wallet.api.WalletDtos.AdminWithdrawalView;
import com.kova.wallet.api.WalletDtos.RejectRequest;
import com.kova.wallet.api.WalletDtos.WithdrawalView;
import com.kova.wallet.application.WalletService;
import com.kova.wallet.domain.Withdrawal;
import com.kova.wallet.domain.WithdrawalStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/withdrawals")
@SecurityRequirement(name = "bearer")
@Tag(name = "Admin: withdrawals", description = "Approve withdrawals over ₦500,000.")
class AdminWithdrawalController {

    private final WalletService wallet;
    private final VendorDirectory vendors;

    AdminWithdrawalController(WalletService wallet, VendorDirectory vendors) {
        this.wallet = wallet;
        this.vendors = vendors;
    }

    @GetMapping
    @Operation(summary = "Withdrawals by status (default: waiting for approval), oldest first.")
    List<AdminWithdrawalView> list(@RequestParam(defaultValue = "AWAITING_APPROVAL") WithdrawalStatus status) {
        return wallet.byStatus(status).stream().map(this::view).toList();
    }

    @PostMapping("/{id}/approve")
    AdminWithdrawalView approve(@PathVariable UUID id) {
        return view(wallet.approve(id, CurrentUser.id()));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Refuse it; the money goes back to the seller's Available balance.")
    AdminWithdrawalView reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest request) {
        return view(wallet.reject(id, CurrentUser.id(), request.reason()));
    }

    private AdminWithdrawalView view(Withdrawal w) {
        String store = vendors.find(w.vendorId()).map(VendorDirectory.VendorSummary::storeName).orElse("?");
        return new AdminWithdrawalView(WithdrawalView.of(w), w.vendorId(), store, w.requestedBy());
    }
}
