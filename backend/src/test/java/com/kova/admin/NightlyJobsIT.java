package com.kova.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import com.kova.shared.maintenance.Cleanup;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

class NightlyJobsIT extends IntegrationTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    List<Cleanup> cleanups;

    JsonNode reconcile(String admin) {
        var r = api.post("/api/v1/admin/reconciliation/run", null, admin);
        assertThat(r.status()).isEqualTo(200);
        return r.body();
    }

    /** Ledger escrow minus held orders: 0 on a clean database. */
    static long gap(JsonNode run) {
        return run.get("pendingKobo").asLong() - run.get("escrowKobo").asLong();
    }

    static List<String> problems(JsonNode run) {
        return run.get("problems").valueStream().map(JsonNode::asString).toList();
    }

    @Test
    void reconciliationMatchesLedgerOrdersAndPaystack() {
        String admin = adminToken();
        JsonNode before = reconcile(admin);
        // Ledger self-checks must always hold. Escrow and Paystack totals are compared as changes, because
        // other test classes (LedgerIT) book entries without orders in the same database.
        assertThat(problems(before)).noneMatch(p -> p.startsWith("Trial") || p.startsWith("Balance drift"));

        Seller seller = seller();
        paidOrder(seller, buyer(), 30_000);
        JsonNode after = reconcile(admin);

        long collected = after.get("collectedKobo").asLong() - before.get("collectedKobo").asLong();
        long booked = after.get("chargedKobo").asLong() - before.get("chargedKobo").asLong();
        assertThat(collected).isPositive().isEqualTo(booked);
        assertThat(after.get("escrowKobo").asLong() - before.get("escrowKobo").asLong()).isEqualTo(3_000_000);
        assertThat(gap(after)).isEqualTo(gap(before));
        assertThat(problems(after)).noneMatch(p -> p.startsWith("Trial") || p.startsWith("Balance drift"));

        assertThat(api.get("/api/v1/admin/reconciliation", admin).body().get(0).get("id").asString())
                .isEqualTo(after.get("id").asString());
        assertThat(api.get("/api/v1/admin/reconciliation", buyer().token()).status()).isEqualTo(403);
    }

    @Test
    void escrowMismatchIsReported() {
        String admin = adminToken();
        String order = paidOrder(seller(), buyer(), 12_000);
        long gapBefore = gap(reconcile(admin));
        // Pretend a bug marked the order complete without releasing the money.
        jdbc.sql("UPDATE orders SET status = 'COMPLETED' WHERE id = :id").param("id", UUID.fromString(order)).update();
        try {
            JsonNode run = reconcile(admin);
            assertThat(run.get("status").asString()).isEqualTo("MISMATCH");
            assertThat(problems(run)).anyMatch(p -> p.startsWith("Escrow mismatch"));
            assertThat(gap(run) - gapBefore).isEqualTo(1_200_000);
        } finally {
            jdbc.sql("UPDATE orders SET status = 'PAID' WHERE id = :id").param("id", UUID.fromString(order)).update();
        }
    }

    @Test
    void cleanupRemovesOnlyOldRows() {
        UUID old = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        jdbc.sql("INSERT INTO processed_messages (consumer, message_id, processed_at) VALUES ('test', :id, now() - interval '31 days')")
                .param("id", old).update();
        jdbc.sql("INSERT INTO processed_messages (consumer, message_id, processed_at) VALUES ('test', :id, now())")
                .param("id", fresh).update();

        cleanups.forEach(c -> c.clean(Instant.now()));

        assertThat(jdbc.sql("SELECT count(*) FROM processed_messages WHERE message_id IN (:ids)")
                .param("ids", List.of(old, fresh)).query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM refresh_tokens WHERE expires_at < now() - interval '1 day'")
                .query(Long.class).single()).isZero();
    }
}
