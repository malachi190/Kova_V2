-- Withdrawals (SYSTEM.md §10.4): Available → Processing → bank. Transfer reference = withdrawal id.

CREATE TABLE withdrawals (
    id              UUID        PRIMARY KEY,
    vendor_id       UUID        NOT NULL,
    requested_by    UUID        NOT NULL,                 -- user id
    idempotency_key TEXT        NOT NULL,
    amount          BIGINT      NOT NULL CHECK (amount >= 100000),   -- minimum ₦1,000
    status          TEXT        NOT NULL CHECK (status IN ('AWAITING_APPROVAL', 'QUEUED', 'PROCESSING',
                                    'SUCCEEDED', 'FAILED', 'REJECTED', 'REVERSED')),
    recipient_code  TEXT        NOT NULL,
    bank_name       TEXT        NOT NULL,
    account_masked  TEXT        NOT NULL,
    account_name    TEXT        NOT NULL,
    transfer_cost   BIGINT,
    failure_reason  TEXT,
    reviewed_by     UUID,
    reviewed_at     TIMESTAMPTZ,
    processing_at   TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    version         BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT withdrawals_idempotency_uq UNIQUE (vendor_id, idempotency_key)
);

-- One withdrawal in progress per vendor at a time (also enforced in code).
CREATE UNIQUE INDEX withdrawals_one_open_uq ON withdrawals (vendor_id)
    WHERE status IN ('AWAITING_APPROVAL', 'QUEUED', 'PROCESSING');
CREATE INDEX withdrawals_vendor_idx ON withdrawals (vendor_id, created_at DESC);
CREATE INDEX withdrawals_status_idx ON withdrawals (status, updated_at);
