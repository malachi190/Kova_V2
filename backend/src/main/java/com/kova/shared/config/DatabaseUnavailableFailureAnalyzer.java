package com.kova.shared.config;

import java.net.ConnectException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/**
 * Turns "could not connect to Postgres at startup" (a 200-line stack trace from Flyway/Hikari) into
 * one clear message. Registered in META-INF/spring.factories.
 */
public class DatabaseUnavailableFailureAnalyzer extends AbstractFailureAnalyzer<ConnectException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, ConnectException cause) {
        if (!mentionsDatabase(rootFailure)) {
            return null;
        }
        return new FailureAnalysis(
                "Kova cannot reach PostgreSQL (" + cause.getMessage() + "). The database is required at startup "
                        + "because schema migrations (Flyway) run before anything else.",
                "Start the local services with `docker compose -f infra/compose.dev.yml up -d` (Postgres on port 5433), "
                        + "or check KOVA_DB_URL / KOVA_DB_USER / KOVA_DB_PASSWORD.",
                cause);
    }

    private static boolean mentionsDatabase(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            String name = t.getClass().getName();
            if (name.startsWith("org.postgresql") || name.startsWith("org.flywaydb") || name.contains("Hikari")
                    || name.contains("DataSource")) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
