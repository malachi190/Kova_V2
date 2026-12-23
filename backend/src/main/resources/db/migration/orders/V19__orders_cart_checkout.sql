-- Cart and multi-seller checkout (SYSTEM.md §9.1, ADR 0010).
--   order_items : the lines of one seller's order. Buy now has one.
--   checkout_id : orders paid together share it; it is the Paystack reference. Buy now: the order's own id.
--   cart_items  : what a signed-in user wants to buy. No prices: they are read live.

ALTER TABLE orders ADD COLUMN checkout_id UUID;
ALTER TABLE orders ADD COLUMN item_titles TEXT;             -- every item's title, for search
UPDATE orders SET checkout_id = id, item_titles = title;
ALTER TABLE orders ALTER COLUMN checkout_id SET NOT NULL;
ALTER TABLE orders ALTER COLUMN item_titles SET NOT NULL;
CREATE INDEX orders_checkout_idx ON orders (checkout_id);
DROP INDEX orders_title_trgm_idx;
CREATE INDEX orders_item_titles_trgm_idx ON orders USING GIN (item_titles gin_trgm_ops);

COMMENT ON COLUMN orders.title IS 'One item: its title. Several: "First item + 2 more" (then quantity = 1 and unit_price = price; the lines are in order_items)';

CREATE TABLE order_items (
    order_id    UUID    NOT NULL REFERENCES orders (id),
    position    INT     NOT NULL,
    listing_id  UUID    NOT NULL,
    title       TEXT    NOT NULL,
    unit_price  BIGINT  NOT NULL CHECK (unit_price > 0),
    quantity    INT     NOT NULL CHECK (quantity BETWEEN 1 AND 10),
    price       BIGINT  NOT NULL CHECK (price = unit_price * quantity),
    PRIMARY KEY (order_id, position)
);

INSERT INTO order_items (order_id, position, listing_id, title, unit_price, quantity, price)
SELECT id, 0, listing_id, title, unit_price, quantity, price FROM orders;

CREATE TABLE cart_items (
    user_id     UUID        NOT NULL,
    listing_id  UUID        NOT NULL,
    quantity    INT         NOT NULL CHECK (quantity BETWEEN 1 AND 10),
    added_at    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, listing_id)
);
