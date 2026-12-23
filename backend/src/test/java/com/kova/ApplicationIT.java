package com.kova;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClient;

/** The whole app starts against real services, Flyway migrates, and the operational endpoints answer. */
class ApplicationIT extends IntegrationTest {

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
    void flywayCreatedAllTables() {
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM information_schema.tables
                        WHERE table_name IN ('outbox', 'processed_messages', 'event_publication', 'users',
                                             'user_roles', 'buyer_profiles', 'refresh_tokens', 'vendor_profiles',
                                             'audit_log', 'ledger_accounts', 'journal_entries', 'journal_lines',
                                             'account_balances', 'listings', 'listing_images', 'orders', 'order_events',
                                             'payment_webhook_events', 'shedlock', 'withdrawals', 'disputes', 'dispute_evidence', 'notifications', 'reconciliation_runs',
                                             'categories', 'listing_reports', 'banned_words', 'order_items', 'cart_items',
                                             'saved_addresses', 'payout_account_changes', 'reviews', 'vendor_trust', 'user_reports', 'conversations', 'chat_messages')
                        """)
                .query(Long.class).single()).isEqualTo(36);
    }
}
