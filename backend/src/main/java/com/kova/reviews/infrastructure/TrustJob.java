package com.kova.reviews.infrastructure;

import com.kova.reviews.application.TrustService;
import com.kova.shared.config.WorkerSchedulingConfig;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Nightly recount, so orders older than 12 months stop counting (SYSTEM.md §7). */
@Component
@Profile("worker")
@ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
class TrustJob {

    private static final Logger log = LoggerFactory.getLogger(TrustJob.class);

    private final TrustService trust;

    TrustJob(TrustService trust) {
        this.trust = trust;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Africa/Lagos")
    @SchedulerLock(name = "reviews.trust-recount", lockAtMostFor = "PT1H")
    void recount() {
        int n = 0;
        for (UUID vendor : trust.known()) {
            try {
                trust.refresh(vendor);
                n++;
            } catch (RuntimeException e) {
                log.error("Trust recount failed for seller {}", vendor, e);
            }
        }
        log.info("Trust records recounted: {}", n);
    }
}
