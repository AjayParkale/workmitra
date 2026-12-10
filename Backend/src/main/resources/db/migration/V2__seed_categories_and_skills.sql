-- Keep the category conflict check and both inserts consistent with concurrent catalog writes.
LOCK TABLE service_categories, skills IN SHARE ROW EXCLUSIVE MODE;

DO $$
DECLARE
    conflict_slug text;
BEGIN
    SELECT existing.slug INTO conflict_slug
    FROM service_categories existing
    JOIN (VALUES ('Home Services', 'home-services'), ('Agriculture', 'agriculture')) AS seed(name, slug)
      ON existing.slug = seed.slug OR lower(existing.name) = lower(seed.name)
    WHERE existing.slug <> seed.slug OR lower(existing.name) <> lower(seed.name)
    ORDER BY existing.id
    LIMIT 1;

    IF FOUND THEN
        RAISE EXCEPTION 'V2 catalog seed conflicts with existing service category slug %', conflict_slug
            USING ERRCODE = '23505';
    END IF;
END;
$$;

INSERT INTO service_categories (name, slug)
VALUES ('Home Services', 'home-services'), ('Agriculture', 'agriculture')
ON CONFLICT (slug) DO NOTHING;

INSERT INTO skills (category_id, name)
SELECT c.id, seed.name
FROM (VALUES
    ('home-services', 'Plumbing'), ('home-services', 'Electrical'), ('home-services', 'Cleaning'),
    ('home-services', 'Painting'), ('home-services', 'Repair'),
    ('agriculture', 'Harvesting'), ('agriculture', 'Sowing'), ('agriculture', 'Weeding')
) AS seed(slug, name)
JOIN service_categories c ON c.slug = seed.slug
ON CONFLICT (category_id, lower(name)) DO NOTHING;
