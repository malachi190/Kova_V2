/**
 * Admin endpoints, audit log, moderation.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Admin")
package com.kova.admin;

import org.springframework.modulith.ApplicationModule;
