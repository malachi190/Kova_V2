/**
 * Users, roles, auth, OTP, refresh tokens, admin + TOTP.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Identity")
package com.kova.identity;

import org.springframework.modulith.ApplicationModule;
