-- Double-entry ledger (SYSTEM.md §10). Every naira Kova holds is in exactly one account.
-- Amounts are BIGINT kobo. Journal tables are append-only; corrections are new entries.

CREATE TABLE ledger_accounts (
    id         UUID        PRIMARY KEY,
    type       TEXT        NOT NULL CHECK (type IN (
                   'PAYSTACK_CLEARING', 'PLATFORM_FEE_REVENUE', 'PAYOUT_FEE_RESERVE', 'PROVIDER_FEE_EXPENSE',
                   'VENDOR_PENDING', 'VENDOR_AVAILABLE', 'WITHDRAWAL_PENDING')),
    owner_id   UUID,                                  -- vendor profile id for per-vendor accounts, NULL for platform ones
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ledger_accounts_owner_matches_type CHECK (
        (type IN ('VENDOR_PENDING', 'VENDOR_AVAILABLE', 'WITHDRAWAL_PENDING')) = (owner_id IS NOT NULL))
);

CREATE UNIQUE INDEX ledger_accounts_platform_uq ON ledger_accounts (type) WHERE owner_id IS NULL;
CREATE UNIQUE INDEX ledger_accounts_owner_uq ON ledger_accounts (type, owner_id) WHERE owner_id IS NOT NULL;

CREATE TABLE journal_entries (
    id              UUID        PRIMARY KEY,
    type            TEXT        NOT NULL,             -- BUYER_PAID, RELEASE, WITHDRAWAL_REQUESTED, ...
    reference       TEXT        NOT NULL,             -- what it is about, e.g. an order or withdrawal id
    idempotency_key TEXT        NOT NULL UNIQUE,      -- posting the same thing twice is a no-op
    created_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX journal_entries_reference_idx ON journal_entries (reference);

CREATE TABLE journal_lines (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entry_id   UUID   NOT NULL REFERENCES journal_entries (id),
    account_id UUID   NOT NULL REFERENCES ledger_accounts (id),
    debit      BIGINT NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit     BIGINT NOT NULL DEFAULT 0 CHECK (credit >= 0),
    CONSTRAINT journal_lines_one_side CHECK ((debit > 0) <> (credit > 0))
);

CREATE INDEX journal_lines_entry_idx ON journal_lines (entry_id);
CREATE INDEX journal_lines_account_idx ON journal_lines (account_id);

-- Current balance per account, on the account's normal side (debit for assets/expenses,
-- credit for what Kova owes or earned). Updated in the posting transaction under FOR UPDATE.
CREATE TABLE account_balances (
    account_id UUID        PRIMARY KEY REFERENCES ledger_accounts (id),
    balance    BIGINT      NOT NULL CHECK (balance >= 0),
    updated_at TIMESTAMPTZ NOT NULL
);

-- An entry must balance: checked at COMMIT (deferred), after all its lines are in.
CREATE FUNCTION journal_entry_must_balance() RETURNS trigger AS $$
DECLARE
    lines INT;
    diff  BIGINT;
BEGIN
    SELECT count(*), coalesce(sum(debit) - sum(credit), 0) INTO lines, diff
    FROM journal_lines WHERE entry_id = NEW.entry_id;
    IF lines < 2 OR diff <> 0 THEN
        RAISE EXCEPTION 'journal entry % does not balance (% lines, debit - credit = %)', NEW.entry_id, lines, diff;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER journal_lines_balanced
    AFTER INSERT ON journal_lines
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION journal_entry_must_balance();

-- Append-only, enforced by the database too.
CREATE FUNCTION ledger_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER journal_entries_no_update_delete
    BEFORE UPDATE OR DELETE ON journal_entries
    FOR EACH ROW EXECUTE FUNCTION ledger_is_append_only();

CREATE TRIGGER journal_lines_no_update_delete
    BEFORE UPDATE OR DELETE ON journal_lines
    FOR EACH ROW EXECUTE FUNCTION ledger_is_append_only();
