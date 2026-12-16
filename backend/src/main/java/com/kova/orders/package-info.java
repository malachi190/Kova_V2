/**
 * Orders, state machine, timers, order events.
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Orders")
package com.kova.orders;

import org.springframework.modulith.ApplicationModule;
