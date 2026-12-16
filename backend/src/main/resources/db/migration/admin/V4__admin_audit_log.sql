-- Audit log: who did what, when, from where, before/after (SYSTEM.md §19). Append-only.
-- Rows arrive from the outbox (audit.recorded events), written by the admin.audit consumer.

CREATE TABLE audit_log (
    id          UUID        PRIMARY KEY,           -- the event id: a redelivered event cannot add a second row
    occurred_at TIMESTAMPTZ NOT NULL,
    action      TEXT        NOT NULL,              -- e.g. admin.login, vendor.kyc-verified
    actor_id    UUID,                              -- NULL = system or anonymous
    target_type TEXT        NOT NULL,
    target_id   TEXT        NOT NULL,
    before      JSONB,
    after       JSONB,
    ip          TEXT,
    user_agent  TEXT,
    request_id  TEXT
);

CREATE INDEX audit_log_occurred_idx ON audit_log (occurred_at DESC, id DESC);
CREATE INDEX audit_log_target_idx ON audit_log (target_type, target_id);
CREATE INDEX audit_log_actor_idx ON audit_log (actor_id);

-- Append-only, enforced by the database too.
CREATE FUNCTION audit_log_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER audit_log_no_update_delete
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_is_append_only();
