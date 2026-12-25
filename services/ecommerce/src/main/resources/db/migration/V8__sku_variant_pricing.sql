ALTER TABLE products ADD CONSTRAINT products_shop_id_unique UNIQUE (shop_id, id);
ALTER TABLE variant_option_values ADD CONSTRAINT variant_option_values_option_id_unique UNIQUE (option_id, id);

CREATE TABLE product_options (
    product_id uuid NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    option_id uuid NOT NULL REFERENCES variant_options(id) ON DELETE RESTRICT,
    position integer NOT NULL,
    CONSTRAINT product_options_pk PRIMARY KEY (product_id, option_id),
    CONSTRAINT product_options_position_unique UNIQUE (product_id, position),
    CONSTRAINT product_options_position_nonnegative CHECK (position >= 0)
);

CREATE TABLE skus (
    id uuid PRIMARY KEY,
    shop_id uuid NOT NULL,
    product_id uuid NOT NULL,
    code varchar(64) COLLATE "C" NOT NULL,
    combination_key text COLLATE "C" NOT NULL,
    barcode varchar(128) COLLATE "C",
    status varchar(16) NOT NULL,
    base_price numeric,
    sale_price numeric,
    sale_starts_at timestamptz,
    sale_ends_at timestamptz,
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL,
    updated_by uuid NOT NULL,
    CONSTRAINT skus_shop_product_fk FOREIGN KEY (shop_id, product_id)
        REFERENCES products(shop_id, id) ON DELETE RESTRICT,
    CONSTRAINT skus_shop_code_unique UNIQUE (shop_id, code),
    CONSTRAINT skus_product_combination_unique UNIQUE (product_id, combination_key),
    CONSTRAINT skus_code_format CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$'),
    CONSTRAINT skus_barcode_format CHECK (barcode IS NULL OR (char_length(barcode) BETWEEN 1 AND 128 AND barcode !~ '[^ -~]')),
    CONSTRAINT skus_status_valid CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT skus_base_price_valid CHECK (
        base_price IS NULL OR (base_price >= 0 AND base_price <= 999999999999 AND base_price = trunc(base_price))
    ),
    CONSTRAINT skus_sale_price_valid CHECK (
        sale_price IS NULL OR (sale_price >= 0 AND sale_price <= 999999999999 AND sale_price = trunc(sale_price))
    ),
    CONSTRAINT skus_sale_tuple_valid CHECK (
        (sale_price IS NULL AND sale_starts_at IS NULL AND sale_ends_at IS NULL)
        OR (base_price IS NOT NULL AND sale_price IS NOT NULL AND sale_starts_at IS NOT NULL AND sale_ends_at IS NOT NULL
            AND sale_price < base_price AND sale_starts_at < sale_ends_at)
    ),
    CONSTRAINT skus_active_price_required CHECK (status <> 'ACTIVE' OR base_price IS NOT NULL)
);

CREATE INDEX skus_product_order ON skus (product_id, code, id);

CREATE TABLE sku_option_values (
    sku_id uuid NOT NULL REFERENCES skus(id) ON DELETE RESTRICT,
    option_id uuid NOT NULL,
    value_id uuid NOT NULL,
    CONSTRAINT sku_option_values_pk PRIMARY KEY (sku_id, option_id),
    CONSTRAINT sku_option_values_option_value_fk FOREIGN KEY (option_id, value_id)
        REFERENCES variant_option_values(option_id, id) ON DELETE RESTRICT
);
CREATE INDEX sku_option_values_value_lookup ON sku_option_values (option_id, value_id);

CREATE FUNCTION prevent_sku_identity_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'SKU history cannot be deleted' USING ERRCODE = '23514';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id
        OR NEW.shop_id IS DISTINCT FROM OLD.shop_id
        OR NEW.product_id IS DISTINCT FROM OLD.product_id
        OR NEW.code IS DISTINCT FROM OLD.code
        OR NEW.combination_key IS DISTINCT FROM OLD.combination_key
        OR NEW.created_at IS DISTINCT FROM OLD.created_at
        OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'SKU identity and creation audit are immutable' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER skus_immutable_identity
    BEFORE UPDATE OR DELETE ON skus
    FOR EACH ROW EXECUTE FUNCTION prevent_sku_identity_mutation();

CREATE FUNCTION prevent_sku_selection_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'SKU selections are immutable' USING ERRCODE = '23514';
END
$$;
CREATE TRIGGER sku_option_values_immutable
    BEFORE UPDATE OR DELETE ON sku_option_values
    FOR EACH ROW EXECUTE FUNCTION prevent_sku_selection_mutation();

CREATE FUNCTION verify_sku_combination() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    sku_uuid uuid;
    expected_key text;
    actual_key text;
BEGIN
    IF TG_TABLE_NAME = 'skus' THEN
        sku_uuid := NEW.id;
    ELSE
        sku_uuid := NEW.sku_id;
    END IF;
    SELECT combination_key INTO expected_key FROM skus WHERE id = sku_uuid;
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;
    SELECT coalesce(string_agg(option_id::text || '=' || value_id::text, ';' ORDER BY option_id::text), '')
      INTO actual_key FROM sku_option_values WHERE sku_id = sku_uuid;
    IF expected_key <> actual_key THEN
        RAISE EXCEPTION 'SKU selections do not match combination key' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END
$$;
CREATE CONSTRAINT TRIGGER skus_combination_matches_selections
    AFTER INSERT ON skus DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION verify_sku_combination();
CREATE CONSTRAINT TRIGGER sku_selections_match_combination
    AFTER INSERT ON sku_option_values DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION verify_sku_combination();
