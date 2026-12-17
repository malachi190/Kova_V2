-- Nightly reconciliation results (SYSTEM.md §7): one row per Lagos day checked. Admins see the latest
-- runs; a MISMATCH also logs an ALERT line for the log-based alert.

CREATE TABLE reconciliation_runs (
    id          UUID        PRIMARY KEY,
    day         DATE        NOT NULL,                 -- the Lagos calendar day compared with Paystack
    status      TEXT        NOT NULL CHECK (status IN ('OK', 'MISMATCH', 'ERROR')),
    collected   BIGINT,                               -- Paystack's total for the day, kobo (NULL if it could not be read)
    charged     BIGINT      NOT NULL,                 -- BUYER_PAID debits in our ledger for the day, kobo
    escrow      BIGINT      NOT NULL,                 -- orders still holding money, kobo
    pending     BIGINT      NOT NULL,                 -- Σ VENDOR_PENDING balances, kobo
    problems    TEXT[]      NOT NULL,
    ran_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX reconciliation_runs_day_idx ON reconciliation_runs (day DESC, ran_at DESC);
