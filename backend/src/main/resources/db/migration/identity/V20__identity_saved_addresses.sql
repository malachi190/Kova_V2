-- Delivery addresses a user saves for checkout (SYSTEM.md §15). Orders keep their own copy, so editing
-- or deleting one never changes an order.
CREATE TABLE saved_addresses (
    id          UUID        PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id),
    name        TEXT        NOT NULL,
    phone       TEXT        NOT NULL,
    address     TEXT        NOT NULL,
    city        TEXT        NOT NULL,
    state       TEXT        NOT NULL,
    is_default  BOOLEAN     NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL
);

CREATE INDEX saved_addresses_user_idx ON saved_addresses (user_id, created_at DESC);
CREATE UNIQUE INDEX saved_addresses_one_default_uq ON saved_addresses (user_id) WHERE is_default;
