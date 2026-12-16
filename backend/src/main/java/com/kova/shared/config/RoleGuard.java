package com.kova.shared.config;

import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Fails fast if the app is started without a role. Kova must run as {@code api}, {@code worker},
 * or both (both is only for tests and quick local runs), or as {@code cli} for one-off commands. Registered in META-INF/spring.factories
 * so it runs before any bean is created.
 */
public class RoleGuard implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    static final Set<String> ROLES = Set.of("api", "worker", "cli");

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        String[] active = event.getEnvironment().getActiveProfiles();
        boolean hasRole = Arrays.stream(active).anyMatch(ROLES::contains);
        if (!hasRole) {
            throw new IllegalStateException(
                    "Kova needs a role. Start with profile 'api', 'worker' or 'cli', e.g. "
                            + "-Dspring-boot.run.profiles=api,local. Active profiles: " + Arrays.toString(active));
        }
    }
}
