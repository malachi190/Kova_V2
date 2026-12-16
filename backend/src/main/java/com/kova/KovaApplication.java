package com.kova;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * One jar, two roles. Start it with profile {@code api} (HTTP) or {@code worker}
 * (outbox relay, consumers, scheduled jobs). See SYSTEM.md §3.2.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class KovaApplication {

    public static void main(String[] args) {
        SpringApplication.run(KovaApplication.class, args);
    }
}
