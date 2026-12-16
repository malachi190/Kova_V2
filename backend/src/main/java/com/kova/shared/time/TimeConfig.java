package com.kova.shared.time;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * All times are stored in UTC ({@code timestamptz}). Lagos time is used only for cron schedules
 * and in the UI. Inject {@link Clock} instead of calling {@code Instant.now()} so tests can fix time.
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    public static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
