package com.kova.payments.api;

/** The payment provider could not be reached or answered with an error. Safe to retry later. */
public class PaymentProviderException extends RuntimeException {

    public PaymentProviderException(String message) {
        super(message);
    }

    public PaymentProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
