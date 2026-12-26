ALTER TABLE skus ADD CONSTRAINT skus_shop_id_unique UNIQUE (shop_id, id);

CREATE TABLE inventory_balances (
    sku_id uuid PRIMARY KEY,
    shop_id uuid NOT NULL,
    on_hand integer NOT NULL DEFAULT 0 CHECK (on_hand >= 0),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    updated_at timestamptz,
    updated_by uuid,
    UNIQUE (shop_id, sku_id),
    FOREIGN KEY (shop_id, sku_id) REFERENCES skus(shop_id, id) ON DELETE RESTRICT,
    CHECK ((version = 0 AND on_hand = 0 AND updated_at IS NULL AND updated_by IS NULL)
        OR (version > 0 AND updated_at IS NOT NULL AND updated_by IS NOT NULL))
);

CREATE TABLE inventory_adjustments (
    id uuid NOT NULL,
    shop_id uuid NOT NULL,
    sku_id uuid NOT NULL,
    delta integer NOT NULL,
    reason varchar(16) NOT NULL,
    note text CHECK (char_length(note) <= 500),
    quantity_before integer NOT NULL CHECK (quantity_before >= 0),
    quantity_after integer NOT NULL CHECK (quantity_after >= 0),
    version_after bigint NOT NULL CHECK (version_after > 0),
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    CONSTRAINT inventory_adjustments_pk PRIMARY KEY (shop_id, id),
    UNIQUE (sku_id, version_after),
    FOREIGN KEY (shop_id, sku_id) REFERENCES inventory_balances(shop_id, sku_id) ON DELETE RESTRICT,
    CHECK (quantity_after = quantity_before::bigint + delta),
    CHECK ((reason = 'RESTOCK' AND delta > 0)
        OR (reason IN ('DAMAGE', 'LOSS') AND delta < 0)
        OR (reason = 'CORRECTION' AND (delta <> 0 OR (quantity_before = 0 AND version_after = 1))))
);

CREATE FUNCTION prevent_inventory_adjustment_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Inventory adjustments are immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER inventory_adjustments_immutable
    BEFORE UPDATE OR DELETE ON inventory_adjustments
    FOR EACH ROW EXECUTE FUNCTION prevent_inventory_adjustment_mutation();
