-- Categories and search on listings (owner request 2026-12-17: marketplace home page with search and
-- categories; pulled forward from Phase 3, SYSTEM.md §15).

ALTER TABLE listings ADD COLUMN category TEXT NOT NULL DEFAULT 'OTHER'
    CHECK (category IN ('PHONES_TABLETS', 'ELECTRONICS', 'COMPUTERS', 'FASHION', 'BEAUTY', 'HOME', 'APPLIANCES',
                        'BABY_KIDS', 'SPORTS', 'VEHICLE_PARTS', 'HOBBIES', 'OTHER'));

-- Full-text search: title words count more than description words. Kept up to date by Postgres.
ALTER TABLE listings ADD COLUMN search_vector tsvector GENERATED ALWAYS AS (
    setweight(to_tsvector('english', title), 'A') || setweight(to_tsvector('english', description), 'B')) STORED;
CREATE INDEX listings_search_idx ON listings USING GIN (search_vector);

-- Typos ("iphnoe"): trigram similarity on the title. pg_trgm is a trusted extension (no superuser needed).
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX listings_title_trgm_idx ON listings USING GIN (title gin_trgm_ops);

CREATE INDEX listings_live_category_idx ON listings (category, published_at DESC) WHERE status IN ('ACTIVE', 'SOLD_OUT');
