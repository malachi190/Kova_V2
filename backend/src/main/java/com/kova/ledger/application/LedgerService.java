package com.kova.ledger.application;

import com.kova.ledger.api.Account;
import com.kova.ledger.api.AccountType.Side;
import com.kova.ledger.api.InsufficientBalanceException;
import com.kova.ledger.api.JournalEntry;
import com.kova.ledger.api.JournalEntry.Posting;
import com.kova.ledger.api.Ledger;
import com.kova.shared.id.UuidV7;
import com.kova.shared.money.Money;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Double-entry ledger on plain SQL (SYSTEM.md §10.3). For each entry, in the caller's transaction:
 * <ol>
 *   <li>insert the entry; an existing idempotency key means it was already posted → stop</li>
 *   <li>find or create the accounts</li>
 *   <li>lock their balance rows {@code FOR UPDATE}, always in account-id order (no deadlocks)</li>
 *   <li>refuse if any balance would go negative, else insert the lines and update the balances</li>
 * </ol>
 * The database checks again: a deferred trigger rejects an unbalanced entry at commit, CHECKs reject
 * negative balances, and triggers reject UPDATE/DELETE on journal rows.
 */
@Service
class LedgerService implements Ledger {

    private static final Logger log = LoggerFactory.getLogger(LedgerService.class);

    private final JdbcClient jdbc;
    private final Clock clock;

    LedgerService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Result post(JournalEntry entry) {
        Instant now = clock.instant();
        UUID entryId = UuidV7.generate(clock);
        Optional<UUID> inserted = jdbc.sql("""
                        INSERT INTO journal_entries (id, type, reference, idempotency_key, created_at)
                        VALUES (:id, :type, :reference, :key, :now)
                        ON CONFLICT (idempotency_key) DO NOTHING
                        RETURNING id
                        """)
                .param("id", entryId)
                .param("type", entry.type().name())
                .param("reference", entry.reference())
                .param("key", entry.idempotencyKey())
                .param("now", Timestamp.from(now))
                .query(UUID.class)
                .optional();
        if (inserted.isEmpty()) {
            log.info("Ledger entry {} already posted", entry.idempotencyKey());
            return Result.DUPLICATE;
        }

        // Net change per account on its normal side, keyed by account id (TreeMap = lock order).
        Map<Account, UUID> ids = new HashMap<>();
        Map<UUID, Long> changes = new TreeMap<>();
        Map<UUID, Account> accounts = new TreeMap<>();
        for (Posting p : entry.postings()) {
            UUID accountId = ids.computeIfAbsent(p.account(), a -> accountId(a, now));
            accounts.put(accountId, p.account());
            long signed = p.side() == p.account().type().normalSide() ? p.amount().kobo() : -p.amount().kobo();
            changes.merge(accountId, signed, Math::addExact);
        }

        for (Map.Entry<UUID, Long> change : changes.entrySet()) {
            UUID accountId = change.getKey();
            long balance = lockBalance(accountId, now);
            long next = Math.addExact(balance, change.getValue());
            if (next < 0) {
                throw new InsufficientBalanceException(accounts.get(accountId), balance, change.getValue());
            }
            jdbc.sql("UPDATE account_balances SET balance = :balance, updated_at = :now WHERE account_id = :id")
                    .param("balance", next)
                    .param("now", Timestamp.from(now))
                    .param("id", accountId)
                    .update();
        }

        for (Posting p : entry.postings()) {
            boolean debit = p.side() == Side.DEBIT;
            jdbc.sql("""
                            INSERT INTO journal_lines (entry_id, account_id, debit, credit)
                            VALUES (:entry, :account, :debit, :credit)
                            """)
                    .param("entry", entryId)
                    .param("account", ids.get(p.account()))
                    .param("debit", debit ? p.amount().kobo() : 0L)
                    .param("credit", debit ? 0L : p.amount().kobo())
                    .update();
        }
        log.info("Ledger {} posted: {} {} ({})", entry.type(), entry.reference(), entry.total(), entry.idempotencyKey());
        return Result.POSTED;
    }

    @Override
    @Transactional(readOnly = true)
    public Money total(com.kova.ledger.api.AccountType type) {
        return Money.ofKobo(jdbc.sql("""
                        SELECT coalesce(sum(b.balance), 0) FROM account_balances b
                        JOIN ledger_accounts a ON a.id = b.account_id WHERE a.type = :type
                        """).param("type", type.name()).query(Long.class).single());
    }

    @Override
    @Transactional(readOnly = true)
    public Money debited(com.kova.ledger.api.EntryType type, Instant from, Instant to) {
        return Money.ofKobo(jdbc.sql("""
                        SELECT coalesce(sum(l.debit), 0) FROM journal_lines l
                        JOIN journal_entries e ON e.id = l.entry_id
                        WHERE e.type = :type AND e.created_at >= :from AND e.created_at < :to
                        """)
                .param("type", type.name()).param("from", Timestamp.from(from)).param("to", Timestamp.from(to))
                .query(Long.class).single());
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<String> invariantProblems() {
        java.util.List<String> problems = new java.util.ArrayList<>();
        var sums = jdbc.sql("SELECT coalesce(sum(debit), 0), coalesce(sum(credit), 0) FROM journal_lines")
                .query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
        if (sums[0] != sums[1]) {
            problems.add("Trial balance off: debits " + sums[0] + " vs credits " + sums[1] + " kobo");
        }
        // Each stored balance must equal its lines, signed by the account's normal side.
        jdbc.sql("""
                        SELECT a.type, a.owner_id, b.balance,
                               coalesce(sum(CASE WHEN a.type IN ('PAYSTACK_CLEARING', 'PROVIDER_FEE_EXPENSE')
                                                 THEN l.debit - l.credit ELSE l.credit - l.debit END), 0) AS computed
                        FROM ledger_accounts a
                        LEFT JOIN account_balances b ON b.account_id = a.id
                        LEFT JOIN journal_lines l ON l.account_id = a.id
                        GROUP BY a.id, a.type, a.owner_id, b.balance
                        HAVING coalesce(b.balance, 0) <> coalesce(sum(CASE WHEN a.type IN ('PAYSTACK_CLEARING', 'PROVIDER_FEE_EXPENSE')
                                                 THEN l.debit - l.credit ELSE l.credit - l.debit END), 0)
                        """)
                .query((rs, i) -> "Balance drift on " + rs.getString(1)
                        + (rs.getObject(2) == null ? "" : " (vendor " + rs.getObject(2) + ")")
                        + ": stored " + rs.getLong(3) + " vs lines " + rs.getLong(4) + " kobo")
                .list().forEach(problems::add);
        return problems;
    }

    @Override
    @Transactional(readOnly = true)
    public Money balance(Account account) {
        return Money.ofKobo(jdbc.sql("""
                        SELECT b.balance FROM account_balances b
                        JOIN ledger_accounts a ON a.id = b.account_id
                        WHERE a.type = :type AND a.owner_id IS NOT DISTINCT FROM :owner
                        """)
                .param("type", account.type().name())
                .param("owner", account.ownerId())
                .query(Long.class)
                .optional()
                .orElse(0L));
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<Movement> statement(UUID vendorId, int limit) {
        return jdbc.sql("""
                        SELECT e.created_at, e.type, e.reference, a.type AS account, l.credit - l.debit AS change
                        FROM journal_lines l
                        JOIN journal_entries e ON e.id = l.entry_id
                        JOIN ledger_accounts a ON a.id = l.account_id
                        WHERE a.owner_id = :vendor
                        ORDER BY e.created_at DESC, l.id DESC
                        LIMIT :limit
                        """)
                .param("vendor", vendorId)
                .param("limit", limit)
                .query((rs, i) -> new Movement(rs.getTimestamp(1).toInstant(),
                        com.kova.ledger.api.EntryType.valueOf(rs.getString(2)), rs.getString(3),
                        com.kova.ledger.api.AccountType.valueOf(rs.getString(4)), rs.getLong(5)))
                .list();
    }

    /** Finds the account, creating it on first use. Safe under concurrency (unique indexes + DO NOTHING). */
    private UUID accountId(Account account, Instant now) {
        jdbc.sql("""
                        INSERT INTO ledger_accounts (id, type, owner_id, created_at)
                        VALUES (:id, :type, :owner, :now)
                        ON CONFLICT DO NOTHING
                        """)
                .param("id", UuidV7.generate(clock))
                .param("type", account.type().name())
                .param("owner", account.ownerId())
                .param("now", Timestamp.from(now))
                .update();
        return jdbc.sql("SELECT id FROM ledger_accounts WHERE type = :type AND owner_id IS NOT DISTINCT FROM :owner")
                .param("type", account.type().name())
                .param("owner", account.ownerId())
                .query(UUID.class)
                .single();
    }

    /** Current balance, with the row locked until the transaction ends. */
    private long lockBalance(UUID accountId, Instant now) {
        jdbc.sql("INSERT INTO account_balances (account_id, balance, updated_at) VALUES (:id, 0, :now) ON CONFLICT DO NOTHING")
                .param("id", accountId)
                .param("now", Timestamp.from(now))
                .update();
        return jdbc.sql("SELECT balance FROM account_balances WHERE account_id = :id FOR UPDATE")
                .param("id", accountId)
                .query(Long.class)
                .single();
    }
}
