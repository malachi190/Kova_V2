package com.kova.identity.application;

import com.kova.shared.error.KovaException;
import org.springframework.http.HttpStatus;

/**
 * Sign-in failures. Services mark their transactions {@code noRollbackFor = AuthException.class}, so
 * what was recorded before the failure (failed-login count, lock, revoked token family) still commits.
 */
public class AuthException extends KovaException {

    public AuthException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }

    public static AuthException invalidCredentials() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email/phone or password is wrong.");
    }

    public static AuthException invalidCode() {
        return new AuthException(HttpStatus.BAD_REQUEST, "INVALID_CODE", "That code is wrong or has expired.");
    }

    public static AuthException invalidRefreshToken() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Your session has ended. Sign in again.");
    }
}
