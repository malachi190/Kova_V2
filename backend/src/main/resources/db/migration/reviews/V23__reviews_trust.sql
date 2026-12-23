-- Trust layer (SYSTEM.md §16): reviews of completed orders, a trust record per seller, reports about people.

CREATE TABLE reviews (
    id            UUID        PRIMARY KEY,
    order_id      UUID        NOT NULL UNIQUE,              -- orders module: one review per order
    buyer_id      UUID        NOT NULL,
    vendor_id     UUID        NOT NULL,
    item_title    TEXT        NOT NULL,
    reviewer_name TEXT        NOT NULL,                     -- "Tunde B.", as shown to everyone
    rating        SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment       TEXT        CHECK (length(comment) <= 1000),
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    reply         TEXT        CHECK (length(reply) <= 1000),
    replied_at    TIMESTAMPTZ,
    hidden_at     TIMESTAMPTZ,                              -- by an admin: not shown, not counted
    hidden_reason TEXT,
    CHECK ((reply IS NULL) = (replied_at IS NULL)),
    CHECK ((hidden_at IS NULL) = (hidden_reason IS NULL))
);

CREATE INDEX reviews_vendor_idx ON reviews (vendor_id, created_at DESC, id DESC);

-- Written by the worker from orders, disputes and reviews of the last 12 months (TrustScore).
CREATE TABLE vendor_trust (
    vendor_id       UUID        PRIMARY KEY,
    completed       INTEGER     NOT NULL,
    shipped         INTEGER     NOT NULL,
    shipped_on_time INTEGER     NOT NULL,
    not_shipped     INTEGER     NOT NULL,                   -- paid orders the seller cancelled or never shipped
    disputes_lost   INTEGER     NOT NULL,
    reviews         INTEGER     NOT NULL,
    rating_sum      INTEGER     NOT NULL,
    score           SMALLINT    CHECK (score BETWEEN 0 AND 100), -- null until there is enough history
    trusted         BOOLEAN     NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

CREATE TABLE user_reports (
    id          UUID        PRIMARY KEY,
    subject_id  UUID        NOT NULL,                       -- who it is about (identity module)
    reporter_id UUID,                                       -- null = Kova itself (LOST_DISPUTES)
    context     TEXT        NOT NULL CHECK (context IN ('STORE', 'ORDER', 'REVIEW', 'CHAT')),
    context_id  UUID        NOT NULL,
    reason      TEXT        NOT NULL CHECK (reason IN ('SCAM', 'OFF_KOVA_PAYMENT', 'FAKE_ITEMS', 'ABUSE', 'OTHER', 'LOST_DISPUTES')),
    note        TEXT        CHECK (length(note) <= 1000),
    status      TEXT        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'UPHELD', 'DISMISSED')),
    created_at  TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    resolved_by UUID,
    CHECK (subject_id <> reporter_id),
    CHECK ((reporter_id IS NULL) = (reason = 'LOST_DISPUTES')),
    CHECK ((status = 'OPEN') = (resolved_at IS NULL))
);

CREATE UNIQUE INDEX user_reports_one_open_idx ON user_reports (subject_id, reporter_id, context, context_id) WHERE status = 'OPEN';
CREATE UNIQUE INDEX user_reports_one_open_system_idx ON user_reports (subject_id) WHERE status = 'OPEN' AND reporter_id IS NULL;
CREATE INDEX user_reports_open_idx ON user_reports (created_at) WHERE status = 'OPEN';
CREATE INDEX user_reports_subject_idx ON user_reports (subject_id, created_at);
