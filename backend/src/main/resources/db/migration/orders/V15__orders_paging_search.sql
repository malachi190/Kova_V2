-- "Load more" order lists and search (owner request 2026-12-18: admins and sellers must reach every
-- order, not just the newest 200).

-- Admin list: newest first across all orders, paged by (created_at, id).
CREATE INDEX orders_created_idx ON orders (created_at DESC, id DESC);

-- Search inside words: item title, the delivery name, the order number. Trigram indexes make
-- ILIKE '%text%' fast. pg_trgm comes from V14; repeated here so this file stands alone.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX orders_title_trgm_idx ON orders USING GIN (title gin_trgm_ops);
CREATE INDEX orders_delivery_name_trgm_idx ON orders USING GIN (delivery_name gin_trgm_ops);
CREATE INDEX orders_ref_trgm_idx ON orders USING GIN (ref gin_trgm_ops);
