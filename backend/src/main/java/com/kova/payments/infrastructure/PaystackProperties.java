package com.kova.payments.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code kova.payments.*}. {@code provider} (checkout, verify, refunds) and {@code payout-provider}
 * (transfers) are {@code paystack} or {@code simulated}. Payouts stay simulated while bank accounts come
 * from the banking simulator, because Paystack cannot pay a simulated recipient.
 */
@ConfigurationProperties("kova.payments")
public record PaystackProperties(String provider, String payoutProvider, String secretKey, String baseUrl) {
}
