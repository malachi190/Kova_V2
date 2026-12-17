package com.kova.admin.infrastructure;

import com.kova.admin.application.Reconciliation;
import com.kova.shared.config.WorkerSchedulingConfig;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Worker: reconciliation at 02:00 Lagos time, after the day has closed (SYSTEM.md §7). */
@Component
@Profile("worker")
@ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
class NightlyJobs {

    private final Reconciliation reconciliation;

    NightlyJobs(Reconciliation reconciliation) {
        this.reconciliation = reconciliation;
    }

    @Scheduled(cron = "0 0 2 * * *", zone = "Africa/Lagos")
    @SchedulerLock(name = "reconciliation", lockAtMostFor = "PT30M")
    void reconcile() {
        reconciliation.runForYesterday();
    }
}
