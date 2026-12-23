/**
 * Buyer and seller chat, with off-app contact detection (SYSTEM.md §17).
 * <p>
 * Layout: {@code api} (controllers, DTOs, events — a {@code @NamedInterface}), {@code application},
 * {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Chat")
package com.kova.chat;

import org.springframework.modulith.ApplicationModule;
