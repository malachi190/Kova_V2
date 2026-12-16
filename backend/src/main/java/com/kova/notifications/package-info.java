/**
 * Email, SMS, in-app notifications, PDF receipts.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Notifications")
package com.kova.notifications;

import org.springframework.modulith.ApplicationModule;
