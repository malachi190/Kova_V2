/**
 * Listings and stock (minimal in Phase 2, full in Phase 3).
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Catalog")
package com.kova.catalog;

import org.springframework.modulith.ApplicationModule;
