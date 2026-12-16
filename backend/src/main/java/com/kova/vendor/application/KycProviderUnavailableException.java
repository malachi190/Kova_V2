package com.kova.vendor.application;

/** Temporary provider failure. The KYC check will be retried (10s → 1m → 5m), then parked in the DLQ. */
public class KycProviderUnavailableException extends RuntimeException {

    public KycProviderUnavailableException(String message) {
        super(message);
    }

    public KycProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
