package com.kova.shared.maintenance;

import com.kova.shared.config.WorkerSchedulingConfig;
import java.time.Clock;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Worker: runs every module's {@link Cleanup} at 03:00 Lagos time (SYSTEM.md §7). */
@Component
@Profile("worker")
@ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
class CleanupJob {

    private static final Logger log = LoggerFactory.getLogger(CleanupJob.class);

    private final List<Cleanup> cleanups;
    private final Clock clock;

    CleanupJob(List<Cleanup> cleanups, Clock clock) {
        this.cleanups = cleanups;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Africa/Lagos")
    @SchedulerLock(name = "cleanup", lockAtMostFor = "PT30M")
    void run() {
        for (Cleanup c : cleanups) {
            try {
                log.info("Cleanup {}: {} rows removed", c.name(), c.clean(clock.instant()));
            } catch (RuntimeException e) {
                log.error("Cleanup {} failed", c.name(), e); // the others still run
            }
        }
    }
}
