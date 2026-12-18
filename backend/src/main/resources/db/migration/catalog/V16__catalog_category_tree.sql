-- Admin-managed category tree, two levels (owner decision 2026-12-18). Replaces the fixed list of V14:
-- its 12 categories become the top level (same slugs, lower-case with dashes) and get subcategories.

CREATE TABLE categories (
    id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    parent_id  UUID        REFERENCES categories (id),
    slug       TEXT        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(slug) <= 60),
    name       TEXT        NOT NULL CHECK (length(name) BETWEEN 2 AND 40),
    icon       TEXT,                                  -- top level only; a key the web app knows
    position   INT         NOT NULL,
    hidden     BOOLEAN     NOT NULL DEFAULT false,    -- hidden: not shown or offered; its listings stay up
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (parent_id IS NULL OR parent_id <> id)
);

CREATE INDEX categories_parent_idx ON categories (parent_id, position);
CREATE UNIQUE INDEX categories_sibling_name_uq
    ON categories (coalesce(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), lower(name));

-- Two levels only: a parent must be top level, and a category with children can't get a parent.
CREATE FUNCTION categories_two_levels() RETURNS trigger AS $$
BEGIN
    IF NEW.parent_id IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM categories WHERE id = NEW.parent_id AND parent_id IS NOT NULL) THEN
            RAISE EXCEPTION 'categories are two levels deep: % is already a subcategory', NEW.parent_id
                USING ERRCODE = 'check_violation';
        END IF;
        IF EXISTS (SELECT 1 FROM categories WHERE parent_id = NEW.id) THEN
            RAISE EXCEPTION 'category % has subcategories, so it must stay top level', NEW.id
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER categories_two_levels BEFORE INSERT OR UPDATE OF parent_id ON categories
    FOR EACH ROW EXECUTE FUNCTION categories_two_levels();

-- Top level: the 12 from V14, in the same order, with their icons.
INSERT INTO categories (slug, name, icon, position) VALUES
    ('phones-tablets', 'Phones & tablets', 'smartphone', 1),
    ('electronics', 'Electronics', 'tv', 2),
    ('computers', 'Computers', 'laptop', 3),
    ('fashion', 'Fashion', 'shirt', 4),
    ('beauty', 'Health & beauty', 'sparkles', 5),
    ('home', 'Home & furniture', 'sofa', 6),
    ('appliances', 'Appliances', 'refrigerator', 7),
    ('baby-kids', 'Babies & kids', 'baby', 8),
    ('sports', 'Sports & fitness', 'dumbbell', 9),
    ('vehicle-parts', 'Vehicle parts', 'car', 10),
    ('hobbies', 'Books, music & games', 'gamepad', 11),
    ('other', 'Other', 'shapes', 12);

-- Subcategories. "Other" has none: it is the catch-all.
INSERT INTO categories (parent_id, slug, name, position)
SELECT p.id, s.slug, s.name, s.position
FROM (VALUES
    ('phones-tablets', 'mobile-phones', 'Mobile phones', 1),
    ('phones-tablets', 'tablets', 'Tablets', 2),
    ('phones-tablets', 'phone-accessories', 'Phone accessories', 3),
    ('phones-tablets', 'smartwatches', 'Smartwatches', 4),
    ('electronics', 'tvs', 'TVs', 1),
    ('electronics', 'audio', 'Audio & headphones', 2),
    ('electronics', 'cameras', 'Cameras', 3),
    ('electronics', 'power-solar', 'Solar, inverters & generators', 4),
    ('computers', 'laptops', 'Laptops', 1),
    ('computers', 'desktops', 'Desktop computers', 2),
    ('computers', 'computer-accessories', 'Computer accessories', 3),
    ('computers', 'printers', 'Printers & scanners', 4),
    ('computers', 'networking', 'Networking', 5),
    ('fashion', 'womens-clothing', 'Women''s clothing', 1),
    ('fashion', 'mens-clothing', 'Men''s clothing', 2),
    ('fashion', 'shoes', 'Shoes', 3),
    ('fashion', 'bags', 'Bags', 4),
    ('fashion', 'watches-jewellery', 'Watches & jewellery', 5),
    ('beauty', 'skincare', 'Skincare', 1),
    ('beauty', 'makeup', 'Makeup', 2),
    ('beauty', 'hair', 'Hair & wigs', 3),
    ('beauty', 'fragrances', 'Fragrances', 4),
    ('beauty', 'wellness', 'Health & wellness', 5),
    ('home', 'furniture', 'Furniture', 1),
    ('home', 'kitchen-dining', 'Kitchen & dining', 2),
    ('home', 'home-decor', 'Home décor', 3),
    ('home', 'bedding-bath', 'Bedding & bath', 4),
    ('appliances', 'fridges-freezers', 'Fridges & freezers', 1),
    ('appliances', 'washing-machines', 'Washing machines', 2),
    ('appliances', 'acs-fans', 'ACs & fans', 3),
    ('appliances', 'kitchen-appliances', 'Kitchen appliances', 4),
    ('baby-kids', 'strollers-car-seats', 'Strollers & car seats', 1),
    ('baby-kids', 'toys', 'Toys', 2),
    ('baby-kids', 'kids-clothing', 'Kids'' clothing', 3),
    ('baby-kids', 'baby-care', 'Baby care', 4),
    ('sports', 'fitness-equipment', 'Fitness equipment', 1),
    ('sports', 'sportswear', 'Sportswear', 2),
    ('sports', 'outdoor-cycling', 'Outdoor & cycling', 3),
    ('vehicle-parts', 'car-parts', 'Car parts', 1),
    ('vehicle-parts', 'car-accessories', 'Car accessories', 2),
    ('vehicle-parts', 'tyres-wheels', 'Tyres & wheels', 3),
    ('vehicle-parts', 'motorcycle-parts', 'Motorcycle parts', 4),
    ('hobbies', 'video-games', 'Video games & consoles', 1),
    ('hobbies', 'books', 'Books', 2),
    ('hobbies', 'musical-instruments', 'Musical instruments', 3),
    ('hobbies', 'arts-crafts', 'Arts & crafts', 4)
) AS s (parent_slug, slug, name, position)
JOIN categories p ON p.slug = s.parent_slug;

-- Listings point at a category row. Existing ones keep their top-level category.
ALTER TABLE listings ADD COLUMN category_id UUID REFERENCES categories (id);
UPDATE listings l SET category_id = c.id FROM categories c WHERE c.slug = lower(replace(l.category, '_', '-'));
ALTER TABLE listings ALTER COLUMN category_id SET NOT NULL;
DROP INDEX listings_live_category_idx;
ALTER TABLE listings DROP COLUMN category;
CREATE INDEX listings_live_category_idx ON listings (category_id, published_at DESC) WHERE status IN ('ACTIVE', 'SOLD_OUT');
