-- Listings (SYSTEM.md §15; Phase 2 subset + photos). Price in kobo. Stock is reserved with one atomic
-- UPDATE ... WHERE stock >= :q (SYSTEM.md §9.1), so two buyers can never get the last item.

CREATE TABLE listings (
    id            UUID        PRIMARY KEY,
    vendor_id     UUID        NOT NULL,                      -- vendor profile id (vendor module), no FK across modules
    title         TEXT        NOT NULL CHECK (length(title) BETWEEN 3 AND 80),
    description   TEXT        NOT NULL CHECK (length(description) <= 4000),
    price         BIGINT      NOT NULL CHECK (price > 0),
    stock         INT         NOT NULL CHECK (stock >= 0),
    delivery_days INT         NOT NULL CHECK (delivery_days BETWEEN 1 AND 14),
    condition     TEXT        NOT NULL CHECK (condition IN ('NEW', 'LIKE_NEW', 'USED')),
    city          TEXT        NOT NULL,
    state         TEXT        NOT NULL,
    status        TEXT        NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'PAUSED', 'SOLD_OUT', 'REMOVED')),
    published_at  TIMESTAMPTZ,                               -- first time it went live: "newest" order
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    version       BIGINT      NOT NULL DEFAULT 0
);

CREATE INDEX listings_vendor_idx ON listings (vendor_id, created_at DESC);
CREATE INDEX listings_newest_idx ON listings (published_at DESC, id DESC) WHERE status IN ('ACTIVE', 'SOLD_OUT');

CREATE TABLE listing_images (
    id           UUID        PRIMARY KEY,
    listing_id   UUID        NOT NULL REFERENCES listings (id),
    object_key   TEXT        NOT NULL UNIQUE,
    position     INT         NOT NULL,                       -- 0 = cover
    content_type TEXT        NOT NULL,
    size_bytes   BIGINT      NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX listing_images_listing_idx ON listing_images (listing_id, position);
