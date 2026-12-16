/**
 * Paystack client, checkout, webhooks, transfers, refunds.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Payments")
package com.kova.payments;

import org.springframework.modulith.ApplicationModule;
