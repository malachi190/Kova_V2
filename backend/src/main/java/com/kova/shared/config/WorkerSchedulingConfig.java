package com.kova.shared.config;

import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Worker only: {@code @Scheduled} jobs, each guarded by ShedLock so it runs on one worker at a time.
 * {@code kova.jobs.enabled=false} turns the timers off (integration tests call the job logic directly).
 */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class WorkerSchedulingConfig {

    @Bean
    LockProvider lockProvider(DataSource dataSource) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(new JdbcTemplate(dataSource))
                .usingDbTime()
                .build());
    }

    /** Marker: job classes use {@code @ConditionalOnProperty(name = JOBS_ENABLED, matchIfMissing = true)}. */
    public static final String JOBS_ENABLED = "kova.jobs.enabled";

    @Bean
    @ConditionalOnProperty(name = JOBS_ENABLED, havingValue = "false")
    Object jobsDisabledNotice() {
        org.slf4j.LoggerFactory.getLogger(WorkerSchedulingConfig.class).info("Scheduled jobs are off (kova.jobs.enabled=false)");
        return new Object();
    }
}
