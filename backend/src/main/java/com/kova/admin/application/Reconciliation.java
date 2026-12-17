package com.kova.admin.application;

import com.kova.ledger.api.AccountType;
import com.kova.ledger.api.EntryType;
import com.kova.ledger.api.Ledger;
import com.kova.orders.api.Orders;
import com.kova.payments.api.PaymentGateway;
import com.kova.shared.id.UuidV7;
import com.kova.shared.money.Money;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The nightly money check (SYSTEM.md §7, §10). Three questions:
 * <ol>
 *   <li>Does the ledger agree with itself? (debits = credits; stored balances = their lines)</li>
 *   <li>Does it agree with the orders? (Σ VENDOR_PENDING = price of every order still holding money)</li>
 *   <li>Does it agree with Paystack? (what Paystack collected on the day = what we booked as BUYER_PAID)</li>
 * </ol>
 * Any "no" is stored as MISMATCH and logged as {@code ALERT}. A payment Kova refunded without a sale
 * (wrong amount, late payment) shows here on purpose: it is money that came in without an order.
 */
@Service
public class Reconciliation {

    private static final Logger log = LoggerFactory.getLogger(Reconciliation.class);
    public static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");

    public record Run(UUID id, LocalDate day, String status, @Nullable Long collectedKobo, long chargedKobo,
                      long escrowKobo, long pendingKobo, List<String> problems, Instant ranAt) {
    }

    private final Ledger ledger;
    private final Orders orders;
    private final PaymentGateway payments;
    private final JdbcClient jdbc;
    private final Clock clock;

    Reconciliation(Ledger ledger, Orders orders, PaymentGateway payments, JdbcClient jdbc, Clock clock) {
        this.ledger = ledger;
        this.orders = orders;
        this.payments = payments;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Checks yesterday (Lagos), the day that has just closed. */
    public Run runForYesterday() {
        return run(LocalDate.now(clock.withZone(LAGOS)).minusDays(1));
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(LAGOS));
    }

    public Run run(LocalDate day) {
        List<String> problems = new ArrayList<>(ledger.invariantProblems());

        Money pending = ledger.total(AccountType.VENDOR_PENDING);
        Money escrow = orders.escrowTotal();
        if (!pending.equals(escrow)) {
            problems.add("Escrow mismatch: vendor pending " + pending + " vs held orders " + escrow);
        }

        Instant from = day.atStartOfDay(LAGOS).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(LAGOS).toInstant();
        Money charged = ledger.debited(EntryType.BUYER_PAID, from, to);
        Money collected = null;
        String status;
        try {
            collected = payments.totalCollected(day);
            if (!collected.equals(charged)) {
                problems.add("Paystack collected " + collected + " on " + day + " but the ledger booked " + charged);
            }
            status = problems.isEmpty() ? "OK" : "MISMATCH";
        } catch (RuntimeException e) {
            problems.add("Could not read Paystack totals: " + e.getMessage());
            status = "ERROR";
        }

        Run run = new Run(UuidV7.generate(clock), day, status, collected == null ? null : collected.kobo(), charged.kobo(),
                escrow.kobo(), pending.kobo(), List.copyOf(problems), clock.instant());
        jdbc.sql("""
                        INSERT INTO reconciliation_runs (id, day, status, collected, charged, escrow, pending, problems, ran_at)
                        VALUES (:id, :day, :status, :collected, :charged, :escrow, :pending, :problems, :ranAt)
                        """)
                .param("id", run.id()).param("day", run.day()).param("status", run.status())
                .param("collected", run.collectedKobo()).param("charged", run.chargedKobo())
                .param("escrow", run.escrowKobo()).param("pending", run.pendingKobo())
                .param("problems", run.problems().toArray(String[]::new))
                .param("ranAt", Timestamp.from(run.ranAt()))
                .update();
        if (run.problems().isEmpty()) {
            log.info("Reconciliation {} OK: collected {} = booked {}; escrow {}", day, collected, charged, escrow);
        } else {
            run.problems().forEach(p -> log.error("ALERT reconciliation {}: {}", day, p));
        }
        return run;
    }

    public List<Run> recent(int limit) {
        return jdbc.sql("SELECT id, day, status, collected, charged, escrow, pending, problems, ran_at FROM reconciliation_runs ORDER BY day DESC, ran_at DESC LIMIT :n")
                .param("n", limit)
                .query((rs, i) -> new Run(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3),
                        rs.getObject(4) == null ? null : rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7),
                        List.of((String[]) rs.getArray(8).getArray()), rs.getTimestamp(9).toInstant()))
                .list();
    }
}
