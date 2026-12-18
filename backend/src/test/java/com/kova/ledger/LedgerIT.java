package com.kova.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kova.IntegrationTest;
import com.kova.ledger.api.Account;
import com.kova.ledger.api.InsufficientBalanceException;
import com.kova.ledger.api.JournalEntry;
import com.kova.ledger.api.Ledger;
import com.kova.ledger.api.LedgerEntries;
import com.kova.shared.money.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

class LedgerIT extends IntegrationTest {

    static final Money PRICE = Money.ofNaira(25_000);
    static final Money FEE = Money.ofNaira(1_025);
    static final Money RESERVE = Money.ofNaira(100);
    static final Money PAYSTACK = Money.ofKobo(49_188);

    @Autowired
    Ledger ledger;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    Ledger.Result post(JournalEntry entry) {
        return tx.execute(s -> ledger.post(entry));
    }

    @Test
    void escrowLifecycleMovesMoneyBetweenAccounts() {
        UUID vendor = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        Money clearingBefore = ledger.balance(Account.clearing());
        Money revenueBefore = ledger.balance(Account.feeRevenue());

        assertThat(post(LedgerEntries.buyerPaid(order, vendor, PRICE, FEE, RESERVE, PAYSTACK))).isEqualTo(Ledger.Result.POSTED);
        assertThat(ledger.balance(Account.vendorPending(vendor))).isEqualTo(PRICE);
        assertThat(ledger.balance(Account.vendorAvailable(vendor))).isEqualTo(Money.ZERO);
        assertThat(ledger.balance(Account.clearing())).isEqualTo(clearingBefore.plus(Money.ofKobo(2_612_500 - 49_188)));
        assertThat(ledger.balance(Account.feeRevenue())).isEqualTo(revenueBefore.plus(FEE));

        post(LedgerEntries.release(order, vendor, PRICE));
        assertThat(ledger.balance(Account.vendorPending(vendor))).isEqualTo(Money.ZERO);
        assertThat(ledger.balance(Account.vendorAvailable(vendor))).isEqualTo(PRICE);

        UUID withdrawal = UUID.randomUUID();
        post(LedgerEntries.withdrawalRequested(withdrawal, vendor, PRICE));
        assertThat(ledger.balance(Account.vendorAvailable(vendor))).isEqualTo(Money.ZERO);
        assertThat(ledger.balance(Account.withdrawalPending(vendor))).isEqualTo(PRICE);

        post(LedgerEntries.withdrawalSucceeded(withdrawal, vendor, PRICE, Money.ofNaira(75)));
        assertThat(ledger.balance(Account.withdrawalPending(vendor))).isEqualTo(Money.ZERO);
    }

    @Test
    void postingTheSameEntryTwiceChangesNothing() {
        UUID vendor = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        JournalEntry paid = LedgerEntries.buyerPaid(order, vendor, PRICE, FEE, RESERVE, PAYSTACK);

        assertThat(post(paid)).isEqualTo(Ledger.Result.POSTED);
        assertThat(post(paid)).isEqualTo(Ledger.Result.DUPLICATE);
        assertThat(ledger.balance(Account.vendorPending(vendor))).isEqualTo(PRICE);
        assertThat(jdbc.sql("SELECT count(*) FROM journal_entries WHERE idempotency_key = :k")
                .param("k", paid.idempotencyKey()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void aBalanceCannotGoNegativeAndNothingIsWritten() {
        UUID vendor = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        // releasing money that was never paid in
        assertThatThrownBy(() -> post(LedgerEntries.release(order, vendor, PRICE)))
                .isInstanceOf(InsufficientBalanceException.class);
        assertThat(ledger.balance(Account.vendorAvailable(vendor))).isEqualTo(Money.ZERO);
        assertThat(jdbc.sql("SELECT count(*) FROM journal_entries WHERE reference = :r")
                .param("r", order.toString()).query(Long.class).single()).isZero();
    }

    @Test
    void postingNeedsTheCallersTransaction() {
        UUID vendor = UUID.randomUUID();
        assertThatThrownBy(() -> ledger.post(LedgerEntries.release(UUID.randomUUID(), vendor, PRICE)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void theDatabaseRejectsAnUnbalancedEntryAtCommit() {
        UUID entry = UUID.randomUUID();
        UUID account = tx.execute(s -> {
            ledger.post(LedgerEntries.buyerPaid(UUID.randomUUID(), UUID.randomUUID(), PRICE, FEE, RESERVE, PAYSTACK));
            return jdbc.sql("SELECT id FROM ledger_accounts WHERE type = 'PAYSTACK_CLEARING'").query(UUID.class).single();
        });
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.sql("INSERT INTO journal_entries (id, type, reference, idempotency_key, created_at) VALUES (:id, 'RELEASE', 'x', :k, now())")
                    .param("id", entry).param("k", "bad:" + entry).update();
            jdbc.sql("INSERT INTO journal_lines (entry_id, account_id, debit, credit) VALUES (:e, :a, 100, 0)")
                    .param("e", entry).param("a", account).update();
            jdbc.sql("INSERT INTO journal_lines (entry_id, account_id, debit, credit) VALUES (:e, :a, 0, 99)")
                    .param("e", entry).param("a", account).update();
        })).rootCause().hasMessageContaining("does not balance");
    }

    @Test
    void journalRowsCannotBeChangedOrDeleted() {
        UUID order = UUID.randomUUID();
        post(LedgerEntries.buyerPaid(order, UUID.randomUUID(), PRICE, FEE, RESERVE, PAYSTACK));
        assertThatThrownBy(() -> jdbc.sql("UPDATE journal_lines SET debit = debit + 1 WHERE entry_id = "
                + "(SELECT id FROM journal_entries WHERE reference = :r)").param("r", order.toString()).update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM journal_entries WHERE reference = :r").param("r", order.toString()).update())
                .hasMessageContaining("append-only");
    }

    @Test
    void concurrentWithdrawalsCannotSpendTheSameMoneyTwice() throws Exception {
        UUID vendor = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        post(LedgerEntries.buyerPaid(order, vendor, PRICE, FEE, RESERVE, PAYSTACK));
        post(LedgerEntries.release(order, vendor, PRICE));

        // ten requests race to withdraw ₦10,000 from ₦25,000: exactly two can win
        List<Callable<Boolean>> attempts = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            attempts.add(() -> {
                try {
                    post(LedgerEntries.withdrawalRequested(UUID.randomUUID(), vendor, Money.ofNaira(10_000)));
                    return true;
                } catch (InsufficientBalanceException e) {
                    return false;
                }
            });
        }
        int wins = 0;
        try (var pool = Executors.newFixedThreadPool(10)) {
            for (Future<Boolean> f : pool.invokeAll(attempts)) {
                wins += f.get() ? 1 : 0;
            }
        }
        assertThat(wins).isEqualTo(2);
        assertThat(ledger.balance(Account.vendorAvailable(vendor))).isEqualTo(Money.ofNaira(5_000));
        assertThat(ledger.balance(Account.withdrawalPending(vendor))).isEqualTo(Money.ofNaira(20_000));
    }
}
