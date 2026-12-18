-- Raw Paystack webhooks (SYSTEM.md §12): stored as received, once. Paystack sends no event id, so the
-- dedup key is "<event>:<data.id>" (or a hash of the body when there is no id). Append-only.

CREATE TABLE payment_webhook_events (
    id          UUID        PRIMARY KEY,
    dedup_key   TEXT        NOT NULL UNIQUE,
    event       TEXT        NOT NULL,                 -- charge.success, transfer.failed, ...
    reference   TEXT,                                 -- our reference (order or withdrawal id) when present
    payload     JSONB       NOT NULL,
    received_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX payment_webhook_events_reference_idx ON payment_webhook_events (reference);
