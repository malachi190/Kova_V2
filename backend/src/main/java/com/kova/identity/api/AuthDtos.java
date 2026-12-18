package com.kova.identity.api;

import com.kova.identity.application.TokenPair;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request and response bodies for {@code /api/v1/auth}. */
public final class AuthDtos {

    private AuthDtos() {
    }

    static final String PASSWORD_RULE = "At least 10 characters.";

    public record VendorSignupRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 20) @Schema(example = "08031234567") String phone,
            @NotBlank @Size(min = 10, max = 128, message = PASSWORD_RULE) String password) {
    }

    public record EmailCodeRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "6 digits.") String code) {
    }

    public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record PasswordResetRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "6 digits.") String code,
            @NotBlank @Size(min = 10, max = 128, message = PASSWORD_RULE) String newPassword) {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {
    }

    public record AdminLoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "6 digits.") String totpCode) {
    }

    public record RefreshRequest(@NotBlank @Size(max = 100) String refreshToken) {
    }

    public record CodeSentResponse(String message, long expiresInSeconds) {
    }

    public record TokenResponse(String tokenType, String accessToken, Instant accessTokenExpiresAt,
                                String refreshToken, Instant refreshTokenExpiresAt) {

        static TokenResponse of(TokenPair pair) {
            return new TokenResponse("Bearer", pair.accessToken(), pair.accessTokenExpiresAt(),
                    pair.refreshToken(), pair.refreshTokenExpiresAt());
        }
    }
}
