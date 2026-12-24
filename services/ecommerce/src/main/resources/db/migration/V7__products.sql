CREATE TABLE products (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL,
    category_id UUID NOT NULL,
    brand_id UUID,
    name VARCHAR(200) NOT NULL,
    slug VARCHAR(200) NOT NULL,
    description VARCHAR(4000),
    publication_status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT products_shop_fk FOREIGN KEY (shop_id) REFERENCES shops(id) ON DELETE RESTRICT,
    CONSTRAINT products_category_fk FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE RESTRICT,
    CONSTRAINT products_brand_fk FOREIGN KEY (brand_id) REFERENCES brands(id) ON DELETE RESTRICT,
    CONSTRAINT products_shop_slug_unique UNIQUE (shop_id, slug),
    CONSTRAINT products_name_valid CHECK (
        name = normalize(name, NFC)
        AND name = btrim(name, chr(1) || chr(2) || chr(3) || chr(4) || chr(5) || chr(6) || chr(7) || chr(8)
            || chr(9) || chr(10) || chr(11) || chr(12) || chr(13) || chr(14) || chr(15) || chr(16)
            || chr(17) || chr(18) || chr(19) || chr(20) || chr(21) || chr(22) || chr(23) || chr(24)
            || chr(25) || chr(26) || chr(27) || chr(28) || chr(29) || chr(30) || chr(31) || chr(32))
        AND char_length(name) BETWEEN 1 AND 200
    ),
    CONSTRAINT products_slug_valid CHECK (
        slug = btrim(slug, chr(1) || chr(2) || chr(3) || chr(4) || chr(5) || chr(6) || chr(7) || chr(8)
            || chr(9) || chr(10) || chr(11) || chr(12) || chr(13) || chr(14) || chr(15) || chr(16)
            || chr(17) || chr(18) || chr(19) || chr(20) || chr(21) || chr(22) || chr(23) || chr(24)
            || chr(25) || chr(26) || chr(27) || chr(28) || chr(29) || chr(30) || chr(31) || chr(32))
        AND char_length(slug) BETWEEN 1 AND 200
        AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'
    ),
    CONSTRAINT products_description_valid CHECK (
        description IS NULL OR (
            description = normalize(description, NFC)
            AND description = btrim(description, chr(1) || chr(2) || chr(3) || chr(4) || chr(5) || chr(6) || chr(7) || chr(8)
                || chr(9) || chr(10) || chr(11) || chr(12) || chr(13) || chr(14) || chr(15) || chr(16)
                || chr(17) || chr(18) || chr(19) || chr(20) || chr(21) || chr(22) || chr(23) || chr(24)
                || chr(25) || chr(26) || chr(27) || chr(28) || chr(29) || chr(30) || chr(31) || chr(32))
            AND char_length(description) BETWEEN 1 AND 4000
        )
    ),
    CONSTRAINT products_publication_status_valid CHECK (publication_status = 'DRAFT'),
    CONSTRAINT products_version_nonnegative CHECK (version >= 0)
);

CREATE INDEX products_shop_created_idx ON products(shop_id, created_at DESC, id ASC);
CREATE INDEX products_category_id_idx ON products(category_id);
CREATE INDEX products_brand_id_idx ON products(brand_id);

CREATE FUNCTION prevent_product_identity_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id IS DISTINCT FROM OLD.id
        OR NEW.shop_id IS DISTINCT FROM OLD.shop_id
        OR NEW.created_at IS DISTINCT FROM OLD.created_at
        OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'immutable Product fields cannot be changed' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER products_immutable_identity
    BEFORE UPDATE ON products
    FOR EACH ROW EXECUTE FUNCTION prevent_product_identity_mutation();
