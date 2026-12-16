package com.kova.vendor.api;

import com.kova.shared.security.CurrentUser;
import com.kova.vendor.api.VendorDtos.BankAccountRequest;
import com.kova.vendor.api.VendorDtos.BankResponse;
import com.kova.vendor.api.VendorDtos.CreateProfileRequest;
import com.kova.vendor.api.VendorDtos.KycRequest;
import com.kova.vendor.api.VendorDtos.ProfileResponse;
import com.kova.vendor.api.VendorDtos.UpdateProfileRequest;
import com.kova.vendor.application.VendorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Vendor onboarding, in order: create store → verify phone ({@code /api/v1/me/phone}) → KYC → bank account.
 * Every call acts on the caller's own profile; there is no vendor id in the URL to tamper with.
 */
@RestController
@RequestMapping("/api/v1/vendor")
@Tag(name = "Vendor", description = "Store profile and onboarding (KYC, payout account).")
class VendorController {

    private final VendorService vendors;

    VendorController(VendorService vendors) {
        this.vendors = vendors;
    }

    @GetMapping("/banks")
    @Operation(summary = "Banks a payout account can be at. Public.")
    List<BankResponse> banks() {
        return vendors.banks().stream().map(b -> new BankResponse(b.code(), b.name())).toList();
    }

    @GetMapping("/profile")
    @PreAuthorize("hasRole('VENDOR')")
    @SecurityRequirement(name = "bearer")
    ProfileResponse profile() {
        return ProfileResponse.of(vendors.get(CurrentUser.id()));
    }

    @PostMapping("/profile")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('VENDOR')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Create the store. Use your legal name: KYC checks it against your BVN.")
    ProfileResponse createProfile(@Valid @RequestBody CreateProfileRequest request) {
        return ProfileResponse.of(vendors.createProfile(CurrentUser.id(), request.storeName(), request.firstName(),
                request.middleName(), request.lastName()));
    }

    @PatchMapping("/profile")
    @PreAuthorize("hasRole('VENDOR')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Rename the store, or fix the legal name before KYC.")
    ProfileResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return ProfileResponse.of(vendors.updateProfile(CurrentUser.id(), request.storeName(), request.firstName(),
                request.middleName(), request.lastName()));
    }

    @PostMapping("/kyc")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasRole('VENDOR')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Submit BVN. The check runs in the background; poll the profile for the result.")
    ProfileResponse submitKyc(@Valid @RequestBody KycRequest request) {
        return ProfileResponse.of(vendors.submitKyc(CurrentUser.id(), request.bvn(), request.dateOfBirth()));
    }

    @PostMapping("/bank-account")
    @PreAuthorize("hasRole('VENDOR')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Set the payout account. The account name must match your verified name.")
    ProfileResponse setBankAccount(@Valid @RequestBody BankAccountRequest request) {
        return ProfileResponse.of(vendors.setBankAccount(CurrentUser.id(), request.bankCode(), request.accountNumber()));
    }
}
