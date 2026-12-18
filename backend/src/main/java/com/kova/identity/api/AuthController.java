package com.kova.identity.api;

import com.kova.identity.api.AuthDtos.AdminLoginRequest;
import com.kova.identity.api.AuthDtos.CodeSentResponse;
import com.kova.identity.api.AuthDtos.EmailCodeRequest;
import com.kova.identity.api.AuthDtos.EmailRequest;
import com.kova.identity.api.AuthDtos.LoginRequest;
import com.kova.identity.api.AuthDtos.PasswordResetRequest;
import com.kova.identity.api.AuthDtos.RefreshRequest;
import com.kova.identity.api.AuthDtos.TokenResponse;
import com.kova.identity.api.AuthDtos.VendorSignupRequest;
import com.kova.identity.application.AuthService;
import com.kova.identity.application.OtpService;
import com.kova.identity.application.TokenService;
import com.kova.shared.ratelimit.RateLimit;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Sign-up, sign-in, token refresh. Public.")
class AuthController {

    private final AuthService auth;
    private final TokenService tokens;
    private final OtpService otp;

    AuthController(AuthService auth, TokenService tokens, OtpService otp) {
        this.auth = auth;
        this.tokens = tokens;
        this.otp = otp;
    }

    @PostMapping("/vendor/signup")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RateLimit("otp-send")
    @Operation(summary = "Start vendor sign-up; emails a 6-digit code. Repeat to get a new code.")
    CodeSentResponse vendorSignup(@Valid @RequestBody VendorSignupRequest request) {
        auth.startVendorSignup(request.email(), request.phone(), request.password());
        return codeSent("We sent a code to your email.");
    }

    @PostMapping("/vendor/signup/verify")
    @RateLimit("otp-verify")
    @Operation(summary = "Confirm the email code; signs the vendor in.")
    TokenResponse vendorSignupVerify(@Valid @RequestBody EmailCodeRequest request) {
        return TokenResponse.of(auth.completeVendorSignup(request.email(), request.code()));
    }

    @PostMapping("/login")
    @RateLimit("login")
    @Operation(summary = "Email + password (vendors).")
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return TokenResponse.of(auth.passwordLogin(request.email(), request.password()));
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RateLimit("otp-send")
    @Operation(summary = "Forgot password, step 1: email a reset code (seller accounts). Same answer for every email.")
    CodeSentResponse forgotPassword(@Valid @RequestBody EmailRequest request) {
        auth.sendPasswordResetCode(request.email());
        return codeSent("If this email has a Kova store account, a code is on its way.");
    }

    @PostMapping("/password/reset")
    @RateLimit("otp-verify")
    @Operation(summary = "Forgot password, step 2: code + new password. Signs out other devices and signs this one in.")
    TokenResponse resetPassword(@Valid @RequestBody PasswordResetRequest request) {
        return TokenResponse.of(auth.resetPassword(request.email(), request.code(), request.newPassword()));
    }

    @PostMapping("/buyer/code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RateLimit("otp-send")
    @Operation(summary = "Passwordless buyer sign-in, step 1: email a code.")
    CodeSentResponse buyerCode(@Valid @RequestBody EmailRequest request) {
        auth.sendBuyerCode(request.email());
        return codeSent("If the email is valid, a code is on its way.");
    }

    @PostMapping("/buyer/verify")
    @RateLimit("otp-verify")
    @Operation(summary = "Passwordless buyer sign-in, step 2: the code. Creates the account on first use.")
    TokenResponse buyerVerify(@Valid @RequestBody EmailCodeRequest request) {
        return TokenResponse.of(auth.buyerLogin(request.email(), request.code()));
    }

    @PostMapping("/admin/login")
    @RateLimit("login")
    @Operation(summary = "Admin sign-in: email + password + authenticator code.")
    TokenResponse adminLogin(@Valid @RequestBody AdminLoginRequest request) {
        return TokenResponse.of(auth.adminLogin(request.email(), request.password(), request.totpCode()));
    }

    @PostMapping("/refresh")
    @RateLimit("refresh")
    @Operation(summary = "Swap a refresh token for a new pair. Each refresh token works once.")
    TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return TokenResponse.of(tokens.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "End this session (revokes the refresh token's family).")
    void logout(@Valid @RequestBody RefreshRequest request) {
        tokens.revoke(request.refreshToken());
    }

    private CodeSentResponse codeSent(String message) {
        return new CodeSentResponse(message, otp.ttl().toSeconds());
    }
}
