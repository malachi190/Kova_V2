package com.kova.shared.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Once the app is up, checks every backing service and logs one summary, e.g.
 * <pre>
 * Kova [api] dependencies: postgres UP · redis DOWN (Connection refused) · mail UP
 *   → start local services: docker compose -f infra/compose.dev.yml up -d
 * </pre>
 * The app keeps running when something is down (owner decision): requests that need it fail,
 * and {@code /actuator/health/readiness} reports DOWN until it is back, so a load balancer or
 * health check sees it. Postgres is the exception: migrations run at startup, so without it the
 * app cannot start ({@link DatabaseUnavailableFailureAnalyzer} explains why in one line).
 */
@Component
class DependencyReport {

    private static final Logger log = LoggerFactory.getLogger(DependencyReport.class);

    private final JdbcClient jdbc;
    private final ObjectProvider<RedisConnectionFactory> redis;
    private final ObjectProvider<ConnectionFactory> rabbit;
    private final ObjectProvider<JavaMailSenderImpl> mail;
    private final Environment env;

    DependencyReport(JdbcClient jdbc, ObjectProvider<RedisConnectionFactory> redis,
                     ObjectProvider<ConnectionFactory> rabbit, ObjectProvider<JavaMailSenderImpl> mail,
                     Environment env) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.rabbit = rabbit;
        this.mail = mail;
        this.env = env;
    }

    @EventListener(ApplicationReadyEvent.class)
    void report() {
        List<String> profiles = Arrays.asList(env.getActiveProfiles());
        Map<String, String> status = new LinkedHashMap<>();
        status.put("postgres", check(() -> jdbc.sql("SELECT 1").query(Integer.class).single()));
        status.put("redis", check(() -> {
            try (var connection = redis.getObject().getConnection()) {
                connection.ping();
            }
        }));
        if (profiles.contains("worker")) { // the API never talks to RabbitMQ
            status.put("rabbitmq", check(() -> rabbit.getObject().createConnection().close()));
        }
        if (profiles.contains("api") || profiles.contains("worker")) {
            status.put("mail", check(() -> mail.getObject().testConnection()));
        }

        List<String> parts = new ArrayList<>();
        status.forEach((name, result) -> parts.add(name + " " + result));
        String role = String.join(",", profiles);
        String line = "Kova [" + role + "] dependencies: " + String.join(" · ", parts);
        if (status.values().stream().allMatch("UP"::equals)) {
            log.info(line);
        } else {
            log.warn("{}\n  → the app is running but not ready. Local services: "
                    + "docker compose -f infra/compose.dev.yml up -d", line);
        }
    }

    private static String check(ThrowingRunnable probe) {
        try {
            probe.run();
            return "UP";
        } catch (Exception e) {
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            return "DOWN (" + root.getClass().getSimpleName() + ": " + root.getMessage() + ")";
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
