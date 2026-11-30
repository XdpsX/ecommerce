\set ON_ERROR_STOP on
BEGIN;
SELECT set_config('local_demo.admin_id', :'admin_id', true);

CREATE TEMPORARY TABLE demo_category_fixture (
    id UUID PRIMARY KEY,
    parent_id UUID,
    name VARCHAR(200) NOT NULL,
    slug VARCHAR(200) NOT NULL,
    status VARCHAR(16) NOT NULL,
    visibility VARCHAR(16) NOT NULL,
    display_order INTEGER NOT NULL,
    depth INTEGER NOT NULL
) ON COMMIT DROP;

INSERT INTO demo_category_fixture(id, parent_id, name, slug, status, visibility, display_order, depth) VALUES
    ('24000000-0000-4000-8000-000000000001', NULL, 'Housewares', 'demo-housewares', 'ACTIVE', 'PUBLIC', 0, 0),
    ('24000000-0000-4000-8000-000000000002', '24000000-0000-4000-8000-000000000001', 'Kitchen and Dining', 'demo-kitchen-dining', 'ACTIVE', 'PUBLIC', 0, 1),
    ('24000000-0000-4000-8000-000000000003', '24000000-0000-4000-8000-000000000002', 'Cookware', 'demo-cookware', 'ACTIVE', 'PUBLIC', 0, 2),
    ('24000000-0000-4000-8000-000000000004', '24000000-0000-4000-8000-000000000002', 'Tableware', 'demo-tableware', 'ACTIVE', 'PUBLIC', 1, 2),
    ('24000000-0000-4000-8000-000000000005', NULL, 'Home Organization', 'demo-home-organization', 'ACTIVE', 'PUBLIC', 1, 0),
    ('24000000-0000-4000-8000-000000000006', '24000000-0000-4000-8000-000000000005', 'Seasonal Storage', 'demo-seasonal-storage', 'INACTIVE', 'PRIVATE', 0, 1),
    ('24000000-0000-4000-8000-000000000007', NULL, 'Electronics', 'demo-electronics', 'ACTIVE', 'PUBLIC', 2, 0),
    ('24000000-0000-4000-8000-000000000008', '24000000-0000-4000-8000-000000000007', 'Accessories', 'demo-electronics-accessories', 'ACTIVE', 'PRIVATE', 0, 1);

SET CONSTRAINTS categories_sibling_order_unique DEFERRED;

DO $seed$
DECLARE
    existing_count BIGINT;
    current_revision BIGINT;
    fixture_depth INTEGER;
    changed_rows INTEGER;
    admin_id UUID := current_setting('local_demo.admin_id')::UUID;
BEGIN
    SELECT revision INTO current_revision
    FROM category_structure_state
    WHERE singleton_id = 1
    FOR UPDATE;

    SELECT COUNT(*) INTO existing_count FROM categories;

    IF existing_count = 0 AND current_revision = 0 THEN
        FOR fixture_depth IN
            SELECT DISTINCT depth FROM demo_category_fixture ORDER BY depth
        LOOP
            INSERT INTO categories(
                id, parent_id, name, slug, description, image_asset_id, status, visibility,
                display_order, version, created_at, created_by, updated_at, updated_by
            )
            SELECT id, parent_id, name, slug, NULL, NULL, status, visibility,
                   display_order, 0, transaction_timestamp(), admin_id,
                   transaction_timestamp(), admin_id
            FROM demo_category_fixture
            WHERE depth = fixture_depth
            ORDER BY display_order, id;
        END LOOP;

        UPDATE category_structure_state
        SET revision = 1
        WHERE singleton_id = 1 AND revision = 0;
        GET DIAGNOSTICS changed_rows = ROW_COUNT;
        IF changed_rows <> 1 THEN
            RAISE EXCEPTION 'Category structure changed while the demo fixture was being applied.';
        END IF;
    ELSIF existing_count = 8
            AND current_revision = 1
            AND NOT EXISTS (
                SELECT id, parent_id, name, slug, status, visibility, display_order, version,
                       description, image_asset_id, created_by, updated_by
                FROM categories
                EXCEPT
                SELECT id, parent_id, name, slug, status, visibility, display_order, 0,
                       NULL::VARCHAR(4000), NULL::UUID, admin_id, admin_id
                FROM demo_category_fixture
            )
            AND NOT EXISTS (
                SELECT id, parent_id, name, slug, status, visibility, display_order, 0,
                       NULL::VARCHAR(4000), NULL::UUID, admin_id, admin_id
                FROM demo_category_fixture
                EXCEPT
                SELECT id, parent_id, name, slug, status, visibility, display_order, version,
                       description, image_asset_id, created_by, updated_by
                FROM categories
            )
            AND NOT EXISTS (SELECT 1 FROM categories WHERE created_at <> updated_at) THEN
        RAISE NOTICE 'The demo category fixture is already present and unchanged; no rows were modified.';
    ELSE
        RAISE EXCEPTION 'Demo seed requires an empty Category hierarchy at revision 0, or the exact unchanged eight-row fixture at revision 1. No data was changed.';
    END IF;
END
$seed$;

COMMIT;
