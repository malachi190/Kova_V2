-- In-app notifications (SYSTEM.md §14): the bell. Written by the worker from order, wallet and dispute events.

CREATE TABLE notifications (
    id         UUID        PRIMARY KEY,
    user_id    UUID        NOT NULL,
    kind       TEXT        NOT NULL,                  -- the event type, e.g. order.paid
    title      TEXT        NOT NULL,
    body       TEXT        NOT NULL,
    link       TEXT        NOT NULL,                  -- path in the web app, e.g. /orders/<id>
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX notifications_user_idx ON notifications (user_id, created_at DESC);
CREATE INDEX notifications_unread_idx ON notifications (user_id) WHERE read_at IS NULL;
