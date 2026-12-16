/**
 * Vendor wallet view and withdrawals.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Wallet")
package com.kova.wallet;

import org.springframework.modulith.ApplicationModule;
