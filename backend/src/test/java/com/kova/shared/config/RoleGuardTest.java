package com.kova.shared.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.mock.env.MockEnvironment;

class RoleGuardTest {

    private final RoleGuard guard = new RoleGuard();

    @Test
    void refusesToStartWithoutARole() {
        assertThatThrownBy(() -> guard.onApplicationEvent(eventWithProfiles("local")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'api', 'worker' or 'cli'");
    }

    @Test
    void startsWithApiWorkerOrCli() {
        assertThatCode(() -> guard.onApplicationEvent(eventWithProfiles("api", "local"))).doesNotThrowAnyException();
        assertThatCode(() -> guard.onApplicationEvent(eventWithProfiles("worker"))).doesNotThrowAnyException();
        assertThatCode(() -> guard.onApplicationEvent(eventWithProfiles("cli", "local"))).doesNotThrowAnyException();
    }

    private static ApplicationEnvironmentPreparedEvent eventWithProfiles(String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return new ApplicationEnvironmentPreparedEvent(new DefaultBootstrapContext(), new SpringApplication(),
                new String[0], env);
    }
}
