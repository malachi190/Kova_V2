/**
 * Vendor profile, onboarding, KYC (BVN), bank account, tier.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Vendor")
package com.kova.vendor;

import org.springframework.modulith.ApplicationModule;
