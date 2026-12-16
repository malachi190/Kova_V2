package com.kova;

import com.kova.shared.messaging.ProbeConsumerConfig;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for integration tests: full app (both roles) against Testcontainers.
 * Subclasses share one Spring context and one set of containers thanks to context caching,
 * as long as they don't add their own configuration.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, ProbeConsumerConfig.class})
@ActiveProfiles({"api", "worker", "test"})
public abstract class IntegrationTest {
}
