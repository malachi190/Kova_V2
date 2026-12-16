/**
 * Double-entry journal, accounts, balances (JdbcClient, append-only).
 * <p>
 * Layout: {@code api} (controllers, DTOs, interfaces other modules may call — a {@code @NamedInterface}),
 * {@code application}, {@code domain}, {@code infrastructure}. Other modules reference this one by ID only.
 */
@ApplicationModule(displayName = "Ledger")
package com.kova.ledger;

import org.springframework.modulith.ApplicationModule;
