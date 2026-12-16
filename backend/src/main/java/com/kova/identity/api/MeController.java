package com.kova.identity.api;

import com.kova.identity.api.AuthDtos.CodeSentResponse;
import com.kova.identity.api.AuthDtos.TokenResponse;
import com.kova.identity.application.AccountService;
import com.kova.identity.application.AccountService.Account;
import com.kova.identity.application.OtpService;
import com.kova.shared.ratelimit.RateLimit;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    record PhoneRequest(@NotBlank @Size(max = 20) String phone) {
    }

    record CodeRequest(@NotBlank @Pattern(regexp = "\\d{6}", message = "6 digits.") String code) {
    }

    private final AccountService accounts;
    private final OtpService otp;

    MeController(AccountService accounts, OtpService otp) {
        this.accounts = accounts;
        this.otp = otp;
    }

    @GetMapping
    Account me() {
        return accounts.get(CurrentUser.id());
    }

    @PostMapping("/become-seller")
    @Operation(summary = "Buyer → buyer + vendor. Returns new tokens with the VENDOR role.")
    TokenResponse becomeSeller(@Valid @RequestBody BecomeSellerRequest request) {
        return TokenResponse.of(accounts.becomeSeller(CurrentUser.id(), request.password(), request.phone()));
    }

    @PostMapping("/phone/code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RateLimit("otp-send")
    @Operation(summary = "Set the phone number and text a code to it.")
    CodeSentResponse phoneCode(@Valid @RequestBody PhoneRequest request) {
        accounts.sendPhoneCode(CurrentUser.id(), request.phone());
        return new CodeSentResponse("We sent a code by SMS.", otp.ttl().toSeconds());
    }

    @PostMapping("/phone/verify")
    @RateLimit("otp-verify")
    Account verifyPhone(@Valid @RequestBody CodeRequest request) {
        return accounts.verifyPhone(CurrentUser.id(), request.code());
    }
}
