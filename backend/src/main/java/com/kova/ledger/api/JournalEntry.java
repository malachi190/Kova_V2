package com.kova.ledger.api;

import com.kova.ledger.api.AccountType.Side;
import com.kova.shared.money.Money;
import java.util.ArrayList;
import java.util.List;

/**
 * One balanced movement of money: debits equal credits, at least two postings, no zero amounts.
 * The idempotency key makes posting it twice harmless (e.g. {@code "buyer-paid:<orderId>"}).
 */
public record JournalEntry(EntryType type, String reference, String idempotencyKey, List<Posting> postings) {

    public record Posting(Account account, Side side, Money amount) {
    }

    public JournalEntry {
        postings = List.copyOf(postings);
        if (postings.size() < 2) {
            throw new IllegalArgumentException("An entry needs at least two postings");
        }
        long debit = 0;
        long credit = 0;
        for (Posting p : postings) {
            if (p.amount().isZero()) {
                throw new IllegalArgumentException("Zero posting to " + p.account());
            }
            if (p.side() == Side.DEBIT) {
                debit = Math.addExact(debit, p.amount().kobo());
            } else {
                credit = Math.addExact(credit, p.amount().kobo());
            }
        }
        if (debit != credit) {
            throw new IllegalArgumentException("Unbalanced " + type + ": debit " + debit + " ≠ credit " + credit + " kobo");
        }
    }

    public static Builder builder(EntryType type, String reference, String idempotencyKey) {
        return new Builder(type, reference, idempotencyKey);
    }

    public Money total() {
        return Money.ofKobo(postings.stream().filter(p -> p.side() == Side.DEBIT).mapToLong(p -> p.amount().kobo()).sum());
    }

    public static final class Builder {
        private final EntryType type;
        private final String reference;
        private final String idempotencyKey;
        private final List<Posting> postings = new ArrayList<>();

        private Builder(EntryType type, String reference, String idempotencyKey) {
            this.type = type;
            this.reference = reference;
            this.idempotencyKey = idempotencyKey;
        }

        /** Adds a debit; a zero amount is skipped (e.g. no Paystack fee on a tiny order). */
        public Builder debit(Account account, Money amount) {
            if (!amount.isZero()) {
                postings.add(new Posting(account, Side.DEBIT, amount));
            }
            return this;
        }

        public Builder credit(Account account, Money amount) {
            if (!amount.isZero()) {
                postings.add(new Posting(account, Side.CREDIT, amount));
            }
            return this;
        }

        public JournalEntry build() {
            return new JournalEntry(type, reference, idempotencyKey, postings);
        }
    }
}
