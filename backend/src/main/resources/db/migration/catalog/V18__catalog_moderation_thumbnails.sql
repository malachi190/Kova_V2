-- Moderation (SYSTEM.md §15): buyers report listings, admins take them down or dismiss the reports,
-- and a list of banned words is checked whenever a seller writes. Plus small photo versions for cards.

-- Taken down by an admin: status REMOVED with these two set (a seller's own delete leaves them null).
ALTER TABLE listings
    ADD COLUMN taken_down_at     TIMESTAMPTZ,
    ADD COLUMN taken_down_reason TEXT,
    ADD CONSTRAINT listings_taken_down_check CHECK (
        (taken_down_at IS NULL) = (taken_down_reason IS NULL)
        AND (taken_down_at IS NULL OR status = 'REMOVED'));

CREATE INDEX listings_taken_down_idx ON listings (taken_down_at DESC) WHERE taken_down_at IS NOT NULL;

CREATE TABLE listing_reports (
    id          UUID        PRIMARY KEY,
    listing_id  UUID        NOT NULL REFERENCES listings (id),
    reporter_id UUID        NOT NULL,                       -- identity module
    reason      TEXT        NOT NULL CHECK (reason IN ('SCAM', 'PROHIBITED', 'FAKE', 'MISLEADING', 'OFFENSIVE', 'OTHER')),
    note        TEXT        CHECK (length(note) <= 1000),
    status      TEXT        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'UPHELD', 'DISMISSED')),
    created_at  TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    resolved_by UUID,
    CHECK ((status = 'OPEN') = (resolved_at IS NULL))
);

-- One open report per person per listing: reporting again changes nothing.
CREATE UNIQUE INDEX listing_reports_one_open_idx ON listing_reports (listing_id, reporter_id) WHERE status = 'OPEN';
CREATE INDEX listing_reports_open_idx ON listing_reports (created_at) WHERE status = 'OPEN';
CREATE INDEX listing_reports_listing_idx ON listing_reports (listing_id, created_at);

-- Lower case, single spaces, letters and digits only (BannedWords.normalize). Matched as whole words.
CREATE TABLE banned_words (
    id         UUID        PRIMARY KEY,
    phrase     TEXT        NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID                                         -- null = seeded here
);

INSERT INTO banned_words (id, phrase, created_at)
SELECT gen_random_uuid(), phrase, now()
FROM unnest(ARRAY[
    'firearm', 'firearms', 'ammunition', 'live bullets', 'explosives',
    'cocaine', 'heroin', 'methamphetamine', 'cannabis', 'marijuana', 'tramadol', 'codeine', 'rohypnol',
    'counterfeit money', 'counterfeit currency', 'fake currency', 'fake naira', 'fake dollars',
    'fake certificate', 'fake passport', 'cloned atm card', 'human parts', 'human organs',
    'pangolin', 'pangolin scales', 'elephant tusk', 'elephant tusks'
]) AS phrase;

-- Small version of a photo for cards and lists; null until the worker has made it (the full photo is used).
ALTER TABLE listing_images ADD COLUMN thumb_key TEXT;

-- Photos uploaded before thumbnails existed: ask the worker for theirs through the outbox.
INSERT INTO outbox (id, type, version, payload, occurred_at)
SELECT gen_random_uuid(), 'listing.photo-added', 1, jsonb_build_object('imageId', id, 'objectKey', object_key), now()
FROM listing_images;
