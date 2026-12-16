package com.kova;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClient;

/** The whole app starts against real services, Flyway migrates, and the operational endpoints answer. */
class ApplicationIT extends IntegrationTest {

    @Value("${local.server.port}")
    int port;

    @Autowired
    JdbcClient jdbc;

    RestClient http;

    @BeforeEach
    void setUp() {
        http = RestClient.create("http://localhost:" + port);
    }

    @Test
    void healthIsUpWithProbes() {
        assertThat(http.get().uri("/actuator/health").retrieve().body(String.class)).contains("\"UP\"");
        assertThat(http.get().uri("/actuator/health/liveness").retrieve().toBodilessEntity().getStatusCode().value())
                .isEqualTo(200);
        assertThat(http.get().uri("/actuator/health/readiness").retrieve().toBodilessEntity().getStatusCode().value())
                .isEqualTo(200);
    }

    @Test
    void servesOpenApiSpec() {
        ResponseEntity<String> spec = http.get().uri("/v3/api-docs").retrieve().toEntity(String.class);
        assertThat(spec.getBody()).contains("Kova API");
        assertThat(spec.getHeaders().getFirst("X-Request-Id")).isNotBlank();
    }

    @Test
    void flywayCreatedTheSharedTables() {
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM information_schema.tables
                        WHERE table_name IN ('outbox', 'processed_messages', 'event_publication')
                        """)
                .query(Long.class).single()).isEqualTo(3);
    }
}
