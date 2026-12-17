package com.kova.orders.infrastructure;

import com.kova.orders.application.OrderSweeper;
import com.kova.shared.config.WorkerSchedulingConfig;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Order timers (SYSTEM.md §7). The logic is in {@link OrderSweeper}; this only schedules and locks. */
@Component
@Profile("worker")
@ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
class OrderJobs {

    private static final Logger log = LoggerFactory.getLogger(OrderJobs.class);

    private final OrderSweeper sweeper;

    OrderJobs(OrderSweeper sweeper) {
        this.sweeper = sweeper;
    }

    @Scheduled(fixedDelayString = "${kova.jobs.sweep-interval:1m}", initialDelayString = "20s")
    @SchedulerLock(name = "orders.expire-checkouts", lockAtMostFor = "PT5M")
    void expireCheckouts() {
        report("Expired checkouts", sweeper.expireCheckouts());
    }

    @Scheduled(fixedDelayString = "${kova.jobs.sweep-interval:1m}", initialDelayString = "25s")
    @SchedulerLock(name = "orders.ship-deadline", lockAtMostFor = "PT5M")
    void shipDeadline() {
        report("Ship deadline passed", sweeper.markShipOverdue());
    }

    @Scheduled(fixedDelayString = "${kova.jobs.sweep-interval:1m}", initialDelayString = "30s")
    @SchedulerLock(name = "orders.grace-expiry", lockAtMostFor = "PT5M")
    void graceExpiry() {
        report("Refunded after grace", sweeper.refundAfterGrace());
    }

    @Scheduled(fixedDelayString = "${kova.jobs.sweep-interval:1m}", initialDelayString = "35s")
    @SchedulerLock(name = "orders.auto-release", lockAtMostFor = "PT5M")
    void autoRelease() {
        report("Auto-released", sweeper.autoRelease());
    }

    @Scheduled(fixedDelayString = "${kova.jobs.reminder-interval:15m}", initialDelayString = "40s")
    @SchedulerLock(name = "orders.reminders", lockAtMostFor = "PT10M")
    void reminders() {
        report("Reminders sent", sweeper.sendReminders());
    }

    @Scheduled(fixedDelayString = "${kova.jobs.stuck-interval:10m}", initialDelayString = "45s")
    @SchedulerLock(name = "orders.stuck-refunds", lockAtMostFor = "PT10M")
    void stuckRefunds() {
        report("Pending refunds checked", sweeper.checkStuckRefunds());
    }

    private static void report(String what, int count) {
        if (count > 0) {
            log.info("{}: {}", what, count);
        }
    }
}
