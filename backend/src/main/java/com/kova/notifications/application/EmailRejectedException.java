package com.kova.notifications.application;

/**
 * The mail server refused this email for good (an SMTP 5xx answer, e.g. "550 invalid recipient").
 * Retrying cannot help, so consumers log it and move on instead of retrying.
 */
public class EmailRejectedException extends RuntimeException {

    public EmailRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
