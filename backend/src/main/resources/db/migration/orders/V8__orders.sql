-- Orders and their history (SYSTEM.md §9). "Buy now": one listing, one order, its own escrow.
-- The listing's title, price and delivery window, and the fee, are copied on at placement (snapshot).

CREATE TABLE orders (
    id                    UUID        PRIMARY KEY,           -- also the Paystack reference
    ref                   TEXT        NOT NULL UNIQUE,       -- KV-XXXXXX, for humans
    buyer_id              UUID        NOT NULL,              -- user id (identity)
    vendor_id             UUID        NOT NULL,              -- vendor profile id (vendor)
    listing_id            UUID        NOT NULL,              -- catalog
    title                 TEXT        NOT NULL,
    unit_price            BIGINT      NOT NULL CHECK (unit_price > 0),
    quantity              INT         NOT NULL CHECK (quantity BETWEEN 1 AND 10),
    price                 BIGINT      NOT NULL CHECK (price > 0),            -- P: unit_price × quantity, the vendor's money
    kova_fee              BIGINT      NOT NULL CHECK (kova_fee > 0),         -- F
    payout_reserve        BIGINT      NOT NULL CHECK (payout_reserve >= 0),  -- R
    total                 BIGINT      NOT NULL CHECK (total = price + kova_fee + payout_reserve),
    fee_version           INT         NOT NULL,
    paystack_fee          BIGINT,                            -- C, from Paystack's verify answer
    delivery_days         INT         NOT NULL,
    status                TEXT        NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'EXPIRED', 'CANCELLED',
                              'SHIPPED', 'SHIP_OVERDUE', 'COMPLETED', 'DISPUTED', 'REFUNDING', 'REFUNDED')),
    payment_flag          TEXT        CHECK (payment_flag IN ('AMOUNT_MISMATCH')),
    paid_amount           BIGINT,                            -- what Paystack says the buyer paid
    checkout_url          TEXT,
    stock_reserved        BOOLEAN     NOT NULL,
    -- delivery address (Phase 3 adds saved addresses)
    delivery_name         TEXT        NOT NULL,
    delivery_phone        TEXT        NOT NULL,
    delivery_address      TEXT        NOT NULL,
    delivery_city         TEXT        NOT NULL,
    delivery_state        TEXT        NOT NULL,
    delivery_note         TEXT,
    -- timers (SYSTEM.md §9.2)
    expires_at            TIMESTAMPTZ NOT NULL,              -- unpaid checkout expiry
    paid_at               TIMESTAMPTZ,
    ship_by               TIMESTAMPTZ,
    grace_until           TIMESTAMPTZ,
    shipped_at            TIMESTAMPTZ,
    tracking_note         TEXT,
    auto_release_at       TIMESTAMPTZ,
    completed_at          TIMESTAMPTZ,
    ship_reminder_at      TIMESTAMPTZ,                       -- when the "ship soon" reminder went out
    confirm_reminder_at   TIMESTAMPTZ,
    -- refunds: requested at REFUNDING, ledger entry only when Paystack confirms (SYSTEM.md §10.2)
    refund_kind           TEXT        CHECK (refund_kind IN ('PRICE_ONLY', 'FULL_MINUS_PROVIDER_FEE')),
    refund_amount         BIGINT,
    refund_id             TEXT,
    refund_status         TEXT        CHECK (refund_status IN ('PENDING', 'PROCESSED', 'FAILED')),
    refund_requested_at   TIMESTAMPTZ,
    refunded_at           TIMESTAMPTZ,
    close_reason          TEXT,
    buyer_ip              TEXT,
    buyer_user_agent      TEXT,
    created_at            TIMESTAMPTZ NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL,
    version               BIGINT      NOT NULL DEFAULT 0
);

CREATE INDEX orders_buyer_idx ON orders (buyer_id, created_at DESC);
CREATE INDEX orders_vendor_idx ON orders (vendor_id, created_at DESC);
-- sweeper jobs (SYSTEM.md §7)
CREATE INDEX orders_expiry_due_idx ON orders (expires_at) WHERE status = 'PENDING_PAYMENT' AND payment_flag IS NULL;
CREATE INDEX orders_ship_by_due_idx ON orders (ship_by) WHERE status = 'PAID';
CREATE INDEX orders_grace_due_idx ON orders (grace_until) WHERE status = 'SHIP_OVERDUE';
CREATE INDEX orders_release_due_idx ON orders (auto_release_at) WHERE status = 'SHIPPED';
CREATE INDEX orders_refunding_idx ON orders (refund_requested_at) WHERE status = 'REFUNDING';

-- Every status change, who made it and why. Append-only.
CREATE TABLE order_events (
    id          UUID        PRIMARY KEY,
    order_id    UUID        NOT NULL REFERENCES orders (id),
    from_status TEXT,
    to_status   TEXT        NOT NULL,
    actor_type  TEXT        NOT NULL CHECK (actor_type IN ('BUYER', 'VENDOR', 'ADMIN', 'SYSTEM')),
    actor_id    UUID,
    reason      TEXT,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX order_events_order_idx ON order_events (order_id, occurred_at);

CREATE FUNCTION order_events_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'order_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER order_events_no_update_delete
    BEFORE UPDATE OR DELETE ON order_events
    FOR EACH ROW EXECUTE FUNCTION order_events_append_only();
