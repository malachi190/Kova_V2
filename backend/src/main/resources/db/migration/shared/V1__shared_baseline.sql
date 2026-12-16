-- Shared kernel baseline: transactional outbox, consumer dedup, Spring Modulith event registry.
-- See SYSTEM.md §6.

-- Events written in the same transaction as a business change; published by the worker relay.
CREATE TABLE outbox (
    id          UUID        PRIMARY KEY,           -- UUIDv7, also the message/event id
    type        TEXT        NOT NULL,              -- e.g. order.paid; also the routing key
    version     INT         NOT NULL CHECK (version > 0),
    payload     JSONB       NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    sent_at     TIMESTAMPTZ                        -- NULL until RabbitMQ confirms it
);

-- The relay only ever scans unsent rows, so index just those.
CREATE INDEX outbox_unsent_idx ON outbox (occurred_at, id) WHERE sent_at IS NULL;

-- One row per (consumer, event) handled. The primary key makes duplicate deliveries harmless.
CREATE TABLE processed_messages (
    consumer     TEXT        NOT NULL,
    message_id   UUID        NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (consumer, message_id)
);

CREATE INDEX processed_messages_processed_at_idx ON processed_messages (processed_at);

-- Spring Modulith event publication registry (schema v2 from spring-modulith-events-jdbc 2.1.1).
-- Makes in-process @ApplicationModuleListener events survive a crash.
CREATE TABLE event_publication (
    id                     UUID        NOT NULL PRIMARY KEY,
    listener_id            TEXT        NOT NULL,
    event_type             TEXT        NOT NULL,
    serialized_event       TEXT        NOT NULL,
    publication_date       TIMESTAMPTZ NOT NULL,
    completion_date        TIMESTAMPTZ,
    status                 TEXT,
    completion_attempts    INT,
    last_resubmission_date TIMESTAMPTZ
);

CREATE INDEX event_publication_serialized_event_hash_idx ON event_publication USING hash (serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON event_publication (completion_date);
