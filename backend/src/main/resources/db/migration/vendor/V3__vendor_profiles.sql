-- Vendor profile, KYC (BVN) and payout bank account. See SYSTEM.md §8.3.

CREATE TABLE vendor_profiles (
    id                 UUID        PRIMARY KEY,
    user_id            UUID        NOT NULL UNIQUE,             -- identity's user; by id only, no FK across modules
    store_name         TEXT        NOT NULL,
    first_name         TEXT        NOT NULL,
    middle_name        TEXT,
    last_name          TEXT        NOT NULL,

    kyc_status         TEXT        NOT NULL CHECK (kyc_status IN ('UNVERIFIED', 'PENDING', 'VERIFIED', 'REJECTED')),
    kyc_provider       TEXT,
    kyc_reference      TEXT,
    kyc_failure_reason TEXT,
    kyc_submitted_at   TIMESTAMPTZ,
    kyc_verified_at    TIMESTAMPTZ,
    bvn_encrypted      TEXT,                                    -- AES-GCM; decrypted only to call the provider
    bvn_last4          TEXT,
    date_of_birth      DATE,

    bank_status        TEXT        NOT NULL CHECK (bank_status IN ('NONE', 'PENDING', 'VERIFIED')),
    bank_code          TEXT,
    bank_name          TEXT,
    account_number     TEXT,
    account_name       TEXT,
    recipient_code     TEXT,                                    -- Paystack transfer recipient
    bank_verified_at   TIMESTAMPTZ,

    tier               TEXT        NOT NULL CHECK (tier IN ('NEW', 'STANDARD')),
    completed_orders   INT         NOT NULL DEFAULT 0 CHECK (completed_orders >= 0),

    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    version            BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX vendor_profiles_store_name_uq ON vendor_profiles (lower(store_name));
