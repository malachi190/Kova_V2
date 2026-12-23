package com.kova.identity.api;

import com.kova.identity.api.AuthDtos.TokenResponse;
import com.kova.identity.application.AccountService;
import com.kova.identity.application.AccountService.Account;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Me", description = "The signed-in user's account.")
@SecurityRequirement(name = "bearer")
class MeController {

    record BecomeSellerRequest(
            @NotBlank @Size(min = 10, max = 128, message = AuthDtos.PASSWORD_RULE) String password,
            @NotBlank @Size(max = 20) String phone) {
    }

    record UpdateMeRequest(@NotBlank @Size(max = 60) String displayName) {
    }

    private final AccountService accounts;

    MeController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    Account me() {
        return accounts.get(CurrentUser.id());
    }

    @PatchMapping
    @Operation(summary = "Change your display name.")
    Account update(@Valid @RequestBody UpdateMeRequest request) {
        return accounts.rename(CurrentUser.id(), request.displayName().trim());
    }

    @PostMapping("/become-seller")
    @Operation(summary = "Buyer → buyer + vendor. Returns new tokens with the VENDOR role.")
    TokenResponse becomeSeller(@Valid @RequestBody BecomeSellerRequest request) {
        return TokenResponse.of(accounts.becomeSeller(CurrentUser.id(), request.password(), request.phone()));
    }

}
