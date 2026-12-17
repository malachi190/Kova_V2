package com.kova.disputes.infrastructure;

import com.kova.disputes.application.DisputeService;
import com.kova.shared.config.WorkerSchedulingConfig;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Dispute response deadline (SYSTEM.md §7): every 15 minutes. */
@Component
@Profile("worker")
@ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
class DisputeJobs {

    private static final Logger log = LoggerFactory.getLogger(DisputeJobs.class);
    private final DisputeService disputes;

    DisputeJobs(DisputeService disputes) {
        this.disputes = disputes;
    }

    @Scheduled(fixedDelayString = "${kova.jobs.reminder-interval:15m}", initialDelayString = "55s")
    @SchedulerLock(name = "disputes.response-deadline", lockAtMostFor = "PT10M")
    void escalate() {
        int n = disputes.escalateOverdue();
        if (n > 0) {
            log.info("Disputes escalated to admins: {}", n);
        }
    }
}
