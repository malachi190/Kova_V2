-- In-app chat (SYSTEM.md §17): one conversation per buyer and listing (a listing has one seller).

CREATE TABLE conversations (
    id                  UUID        PRIMARY KEY,
    listing_id          UUID        NOT NULL,               -- catalog module
    vendor_id           UUID        NOT NULL,
    buyer_id            UUID        NOT NULL,               -- user ids (identity module)
    seller_id           UUID        NOT NULL,
    title               TEXT        NOT NULL,               -- the listing's title when the chat started
    created_at          TIMESTAMPTZ NOT NULL,
    last_message_at     TIMESTAMPTZ,                        -- null until someone writes: not listed before that
    last_message        TEXT,
    last_sender_id      UUID,
    buyer_unread        INTEGER     NOT NULL DEFAULT 0,
    seller_unread       INTEGER     NOT NULL DEFAULT 0,
    buyer_unread_since  TIMESTAMPTZ,                        -- oldest unread message; null = all read
    seller_unread_since TIMESTAMPTZ,
    buyer_notified_at   TIMESTAMPTZ,                        -- told by bell and email; cleared on reading
    seller_notified_at  TIMESTAMPTZ,
    UNIQUE (buyer_id, listing_id),
    CHECK (buyer_id <> seller_id)
);

CREATE INDEX conversations_buyer_idx ON conversations (buyer_id, last_message_at DESC, id DESC);
CREATE INDEX conversations_seller_idx ON conversations (seller_id, last_message_at DESC, id DESC);
CREATE INDEX conversations_buyer_unread_idx ON conversations (buyer_unread_since) WHERE buyer_unread_since IS NOT NULL AND buyer_notified_at IS NULL;
CREATE INDEX conversations_seller_unread_idx ON conversations (seller_unread_since) WHERE seller_unread_since IS NOT NULL AND seller_notified_at IS NULL;

CREATE TABLE chat_messages (
    id              UUID        PRIMARY KEY,
    conversation_id UUID        NOT NULL REFERENCES conversations (id),
    sender_id       UUID        NOT NULL,
    client_id       UUID        NOT NULL,                   -- made by the sender's browser: a retry never posts twice
    body            TEXT        NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    created_at      TIMESTAMPTZ NOT NULL,
    flags           TEXT        NOT NULL DEFAULT '',        -- what ContactDetector found, comma separated
    reviewed_at     TIMESTAMPTZ,                            -- an admin looked at the flag
    UNIQUE (conversation_id, client_id)
);

CREATE INDEX chat_messages_page_idx ON chat_messages (conversation_id, created_at DESC, id DESC);
CREATE INDEX chat_messages_flagged_idx ON chat_messages (created_at) WHERE flags <> '' AND reviewed_at IS NULL;
