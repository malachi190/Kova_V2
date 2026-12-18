-- Disputes (SYSTEM.md §13): buyer opens on a SHIPPED order before auto-release, seller has 48h to
-- respond, an admin decides full release or full refund (price only). One dispute per order.

CREATE TABLE disputes (
    id                  UUID        PRIMARY KEY,
    ref                 TEXT        NOT NULL UNIQUE,
    order_id            UUID        NOT NULL UNIQUE,      -- orders module
    buyer_id            UUID        NOT NULL,
    vendor_id           UUID        NOT NULL,
    reason              TEXT        NOT NULL CHECK (reason IN ('NOT_RECEIVED', 'NOT_AS_DESCRIBED', 'DAMAGED', 'FAKE')),
    buyer_note          TEXT        NOT NULL,
    status              TEXT        NOT NULL CHECK (status IN ('AWAITING_SELLER', 'AWAITING_ADMIN', 'RESOLVED')),
    respond_by          TIMESTAMPTZ NOT NULL,
    seller_note         TEXT,
    seller_responded_at TIMESTAMPTZ,
    escalated_at        TIMESTAMPTZ,
    resolution          TEXT        CHECK (resolution IN ('RELEASED_TO_SELLER', 'REFUNDED_TO_BUYER')),
    resolution_note     TEXT,
    resolved_by         UUID,
    resolved_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    version             BIGINT      NOT NULL DEFAULT 0
);

CREATE INDEX disputes_status_idx ON disputes (status, created_at);
CREATE INDEX disputes_respond_by_idx ON disputes (respond_by) WHERE status = 'AWAITING_SELLER';
CREATE INDEX disputes_buyer_idx ON disputes (buyer_id);
CREATE INDEX disputes_vendor_idx ON disputes (vendor_id);

CREATE TABLE dispute_evidence (
    id           UUID        PRIMARY KEY,
    dispute_id   UUID        NOT NULL REFERENCES disputes (id),
    side         TEXT        NOT NULL CHECK (side IN ('BUYER', 'SELLER')),
    object_key   TEXT        NOT NULL UNIQUE,
    content_type TEXT        NOT NULL,
    size_bytes   BIGINT      NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX dispute_evidence_dispute_idx ON dispute_evidence (dispute_id, created_at);
