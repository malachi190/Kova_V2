/**
 * Reviews, trust score and badge, reports about people (SYSTEM.md §16).
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Reviews and trust")
package com.kova.reviews;

import org.springframework.modulith.ApplicationModule;
