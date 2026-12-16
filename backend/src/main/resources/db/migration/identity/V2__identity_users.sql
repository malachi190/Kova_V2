-- Identity: users, roles, buyer profiles, refresh tokens. See SYSTEM.md §8.

CREATE TABLE users (
    id                    UUID        PRIMARY KEY,                 -- UUIDv7
    email                 TEXT        NOT NULL,                    -- trimmed + lower-cased
    email_verified_at     TIMESTAMPTZ,
    phone                 TEXT,                                    -- E.164 (+234...), may be unverified
    phone_verified_at     TIMESTAMPTZ,
    password_hash         TEXT,                                    -- Argon2id; NULL for passwordless buyers
    totp_secret_encrypted TEXT,                                    -- admins only, AES-GCM
    totp_last_step        BIGINT,                                  -- last accepted TOTP step (no code replay)
    status                TEXT        NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    failed_logins         INT         NOT NULL DEFAULT 0 CHECK (failed_logins >= 0),
    locked_until          TIMESTAMPTZ,
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL,
    version               BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX users_email_uq ON users (email);
-- A phone number belongs to one account once verified. Unverified numbers may repeat, so nobody can
-- block someone else's number by typing it in first.
CREATE UNIQUE INDEX users_verified_phone_uq ON users (phone) WHERE phone_verified_at IS NOT NULL;

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users (id),
    role    TEXT NOT NULL CHECK (role IN ('BUYER', 'VENDOR', 'ADMIN')),
    PRIMARY KEY (user_id, role)
);

CREATE TABLE buyer_profiles (
    user_id      UUID        PRIMARY KEY REFERENCES users (id),
    display_name TEXT        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL
);

-- Refresh tokens are stored hashed. Every login starts a family; each refresh marks the old token used
-- and adds a new one to the same family. A used token showing up again means it was stolen: the whole
-- family is revoked.
CREATE TABLE refresh_tokens (
    id            UUID        PRIMARY KEY,
    user_id       UUID        NOT NULL REFERENCES users (id),
    family_id     UUID        NOT NULL,
    token_hash    TEXT        NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    used_at       TIMESTAMPTZ,
    revoked_at    TIMESTAMPTZ,
    revoke_reason TEXT,
    ip            TEXT,
    user_agent    TEXT
);

CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);
CREATE INDEX refresh_tokens_expires_idx ON refresh_tokens (expires_at);
