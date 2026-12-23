-- An admin can suspend an account after reports (SYSTEM.md §16). status DISABLED already existed.
ALTER TABLE users
    ADD COLUMN suspended_at     TIMESTAMPTZ,
    ADD COLUMN suspended_reason TEXT;

CREATE INDEX users_suspended_idx ON users (suspended_at DESC) WHERE suspended_at IS NOT NULL;
