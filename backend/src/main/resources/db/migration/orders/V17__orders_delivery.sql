-- Release on proof of delivery (SYSTEM.md §9.4, owner decision 2026-12-18).
-- SHIPPED → DELIVERED (buyer's delivery code entered by the rider or seller, or the buyer's tap)
-- → 24h check window → COMPLETED. auto_release_at stays the one "money releases at" time.

ALTER TABLE orders DROP CONSTRAINT orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'EXPIRED', 'CANCELLED',
    'SHIPPED', 'SHIP_OVERDUE', 'DELIVERED', 'COMPLETED', 'DISPUTED', 'REFUNDING', 'REFUNDED'));

ALTER TABLE orders
    ADD COLUMN ship_method             TEXT CHECK (ship_method IN ('OWN_RIDER', 'COURIER', 'WAYBILL')),
    ADD COLUMN carrier                 TEXT,
    ADD COLUMN tracking_number         TEXT,
    ADD COLUMN expected_by             TIMESTAMPTZ,
    ADD COLUMN delivered_at            TIMESTAMPTZ,
    ADD COLUMN delivered_via           TEXT CHECK (delivered_via IN ('RIDER_LINK', 'SELLER', 'BUYER')),
    ADD COLUMN delivery_code_encrypted TEXT,           -- the buyer's 6-digit code, encrypted (FieldEncryptor)
    ADD COLUMN code_attempts           INT  NOT NULL DEFAULT 0,
    ADD COLUMN code_locked_at          TIMESTAMPTZ,    -- 5 wrong codes: entry locked until an admin unlocks
    ADD COLUMN rider_token_hash        TEXT UNIQUE,    -- SHA-256 of the rider link token; the token itself is never stored
    ADD COLUMN check_reminder_at       TIMESTAMPTZ;

DROP INDEX orders_release_due_idx;
CREATE INDEX orders_release_due_idx ON orders (auto_release_at) WHERE status IN ('SHIPPED', 'DELIVERED');
