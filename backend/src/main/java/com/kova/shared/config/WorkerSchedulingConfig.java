package com.kova.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** {@code @Scheduled} jobs run only in the worker. The API never runs background jobs. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
@EnableScheduling
public class WorkerSchedulingConfig {
}
