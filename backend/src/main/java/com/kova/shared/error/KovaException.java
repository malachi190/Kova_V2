package com.kova.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Base for business errors. {@code code} is a stable, machine-readable string
 * (e.g. {@code ORDER_NOT_FOUND}) the frontend can switch on; the message is for humans.
 */
public class KovaException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public KovaException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static KovaException notFound(String code, String message) {
        return new KovaException(HttpStatus.NOT_FOUND, code, message);
    }

    public static KovaException conflict(String code, String message) {
        return new KovaException(HttpStatus.CONFLICT, code, message);
    }

    public static KovaException badRequest(String code, String message) {
        return new KovaException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static KovaException forbidden(String code, String message) {
        return new KovaException(HttpStatus.FORBIDDEN, code, message);
    }

    public static KovaException unprocessable(String code, String message) {
        return new KovaException(HttpStatus.UNPROCESSABLE_CONTENT, code, message);
    }
}
