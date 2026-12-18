package com.kova.orders.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code kova.orders.*} timers (SYSTEM.md §7, §9.2, §11.2). Money limits are in kobo.
 *
 * @param checkoutTtl          unpaid order expires after this (30 min)
 * @param grace                after a missed ship-by date, before the automatic refund (24 h)
 * @param releaseAfter         after max(ship_by, shipped_at), escrow is released (48 h)
 * @param reminderBefore       reminders go out this long before a deadline (24 h)
 * @param refundCheckAfter     a refund still pending after this is checked with Paystack (10 min)
 * @param newVendorMaxOrder    tier NEW: max price per order (₦100,000)
 * @param newVendorMaxExposure tier NEW: max escrow + unpaid orders (₦300,000)
 */
@ConfigurationProperties("kova.orders")
public record OrderProperties(Duration checkoutTtl, Duration grace, Duration checkWindow, Duration unconfirmedRelease,
                              Duration maxTransit, Duration reminderBefore, Duration checkReminderBefore,
                              Duration refundCheckAfter, long newVendorMaxOrder, long newVendorMaxExposure) {
}
