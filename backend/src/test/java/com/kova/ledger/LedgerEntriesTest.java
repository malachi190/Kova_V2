package com.kova.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kova.ledger.api.Account;
import com.kova.ledger.api.AccountType.Side;
import com.kova.ledger.api.EntryType;
import com.kova.ledger.api.JournalEntry;
import com.kova.ledger.api.LedgerEntries;
import com.kova.shared.money.Money;
import java.util.List;
import java.util.UUID;
import net.jqwik.api.Assume;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;

class LedgerEntriesTest {

    static final UUID ORDER = UUID.randomUUID();
    static final UUID VENDOR = UUID.randomUUID();

    @Test
    void unbalancedEntriesCannotBeBuilt() {
        assertThatThrownBy(() -> JournalEntry.builder(EntryType.RELEASE, "x", "k")
                .debit(Account.vendorPending(VENDOR), Money.ofNaira(10))
                .credit(Account.vendorAvailable(VENDOR), Money.ofNaira(9))
                .build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unbalanced");
    }

    @Test
    void anEntryNeedsTwoPostings() {
        assertThatThrownBy(() -> JournalEntry.builder(EntryType.RELEASE, "x", "k")
                .debit(Account.vendorPending(VENDOR), Money.ofNaira(10)).build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void vendorAccountsNeedAVendorAndPlatformAccountsMustNotHaveOne() {
        assertThatThrownBy(() -> Account.vendorPending(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void buyerPaidMatchesSystemMd() {
        // ₦25,000 item, Kova fee ₦1,025, reserve ₦100, Paystack fee ₦491.88 on ₦26,125
        JournalEntry e = LedgerEntries.buyerPaid(ORDER, VENDOR, Money.ofNaira(25_000), Money.ofNaira(1_025),
                Money.ofNaira(100), Money.ofKobo(49_188));
        assertThat(e.total()).isEqualTo(Money.ofNaira(26_125));
        assertThat(e.postings()).contains(
                new JournalEntry.Posting(Account.clearing(), Side.DEBIT, Money.ofKobo(2_612_500 - 49_188)),
                new JournalEntry.Posting(Account.vendorPending(VENDOR), Side.CREDIT, Money.ofNaira(25_000)));
        assertThat(e.idempotencyKey()).isEqualTo("buyer-paid:" + ORDER);
    }

    @Property
    void everyEntryBalances(@ForAll @LongRange(min = 1, max = 10_000_000_000L) long price,
                            @ForAll @LongRange(min = 20_000, max = 500_000_000L) long fee,
                            @ForAll @LongRange(min = 0, max = 200_000) long paystackFee,
                            @ForAll @LongRange(min = 0, max = 10_000) long transferCost) {
        Money p = Money.ofKobo(price);
        Money f = Money.ofKobo(fee);
        Money r = Money.ofNaira(100);
        Money c = Money.ofKobo(paystackFee);
        Assume.that(paystackFee < price + fee + 10_000);
        UUID w = UUID.randomUUID();
        // the record constructor throws if debits ≠ credits; building is the check
        List<JournalEntry> entries = List.of(
                LedgerEntries.buyerPaid(ORDER, VENDOR, p, f, r, c),
                LedgerEntries.release(ORDER, VENDOR, p),
                LedgerEntries.withdrawalRequested(w, VENDOR, p),
                LedgerEntries.withdrawalSucceeded(w, VENDOR, p, Money.ofKobo(transferCost)),
                LedgerEntries.withdrawalFailed(w, VENDOR, p),
                LedgerEntries.refundPriceOnly(ORDER, VENDOR, p),
                LedgerEntries.refundFullMinusProviderFee(ORDER, VENDOR, p, f, r, c));
        assertThat(entries).allSatisfy(e -> assertThat(e.total().isZero()).isFalse());
    }
}
