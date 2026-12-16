package com.kova;

import com.kova.shared.messaging.ProbeConsumerConfig;
import com.kova.support.Api;
import com.kova.support.MailpitClient;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Value;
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

    @Value("${local.server.port}")
    protected int port;

    @Value("${kova.test.mailpit-url}")
    private String mailpitUrl;

    protected Api api;
    protected MailpitClient mailpit;

    @BeforeEach
    void setUpClients() {
        api = new Api(port);
        mailpit = new MailpitClient(mailpitUrl);
    }

    /** A fresh address per test, so tests never see each other's codes. */
    protected static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 12) + "@test.kova.local";
    }

    /** A fresh valid Nigerian mobile number (+23480 + 8 random digits). */
    protected static String uniquePhone() {
        return "+23480" + String.format("%08d", (long) (Math.random() * 100_000_000L));
    }
}
