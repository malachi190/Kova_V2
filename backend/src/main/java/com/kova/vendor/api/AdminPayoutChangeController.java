package com.kova.vendor.api;

import com.kova.identity.api.UserDirectory;
import com.kova.shared.security.CurrentUser;
import com.kova.vendor.api.VendorDtos.AdminPayoutChangeView;
import com.kova.vendor.api.VendorDtos.PayoutChangeView;
import com.kova.vendor.api.VendorDtos.RejectChangeRequest;
import com.kova.vendor.application.PayoutChangeService;
import com.kova.vendor.application.PayoutChangeService.Review;
import com.kova.vendor.domain.VendorProfile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/payout-changes")
@SecurityRequirement(name = "bearer")
@Tag(name = "Admin: payout accounts", description = "Approve or decline a seller's new payout account.")
class AdminPayoutChangeController {

    private final PayoutChangeService changes;
    private final UserDirectory users;

    AdminPayoutChangeController(PayoutChangeService changes, UserDirectory users) {
        this.changes = changes;
        this.users = users;
    }

    @GetMapping
    @Operation(summary = "Changes waiting for a decision, oldest first; decided=true: the last 100 decided.")
    List<AdminPayoutChangeView> list(@RequestParam(defaultValue = "false") boolean decided) {
        return changes.list(decided).stream().map(this::view).toList();
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Withdrawals go to the new account from now on. The seller is emailed. Audit-logged.")
    AdminPayoutChangeView approve(@PathVariable UUID id) {
        return view(changes.approve(id, CurrentUser.id()));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Keep the old account. The seller sees the reason. Audit-logged.")
    AdminPayoutChangeView reject(@PathVariable UUID id, @Valid @RequestBody RejectChangeRequest request) {
        return view(changes.reject(id, CurrentUser.id(), request.reason()));
    }

    private AdminPayoutChangeView view(Review r) {
        VendorProfile v = r.vendor();
        String legalName = Stream.of(v.firstName(), v.middleName(), v.lastName()).filter(Objects::nonNull).collect(Collectors.joining(" "));
        return new AdminPayoutChangeView(PayoutChangeView.of(r.change()), v.id(), v.storeName(), legalName,
                users.find(v.userId()).map(UserDirectory.UserSummary::email).orElse(null), r.change().oldBankName(),
                r.change().oldAccount(), r.change().requestedIp());
    }
}
