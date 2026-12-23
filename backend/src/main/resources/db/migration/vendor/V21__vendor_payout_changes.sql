-- Changing a payout account (SYSTEM.md §8.3): the seller confirms with an emailed code, the new account's name
-- is checked, then an admin decides. The old account keeps being used until then.
CREATE TABLE payout_account_changes (
    id              UUID        PRIMARY KEY,
    vendor_id       UUID        NOT NULL REFERENCES vendor_profiles (id),
    status          TEXT        NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    bank_code       TEXT        NOT NULL,
    bank_name       TEXT        NOT NULL,
    account_number  TEXT        NOT NULL,
    account_name    TEXT,                                   -- what the bank says; checked against the legal name
    old_bank_name   TEXT        NOT NULL,
    old_account     TEXT        NOT NULL,                   -- masked
    requested_ip    TEXT,
    requested_at    TIMESTAMPTZ NOT NULL,
    decided_at      TIMESTAMPTZ,
    decided_by      UUID,
    reject_reason   TEXT,
    version         BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX payout_account_changes_one_pending_uq ON payout_account_changes (vendor_id) WHERE status = 'PENDING';
CREATE INDEX payout_account_changes_vendor_idx ON payout_account_changes (vendor_id, requested_at DESC);
CREATE INDEX payout_account_changes_status_idx ON payout_account_changes (status, requested_at);
