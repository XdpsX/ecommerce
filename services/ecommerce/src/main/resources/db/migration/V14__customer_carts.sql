CREATE TABLE customer_carts (
    subject uuid NOT NULL,
    shop_id uuid NOT NULL REFERENCES shops(id) ON DELETE RESTRICT,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    PRIMARY KEY (subject, shop_id)
);

-- Product is determined by the scoped SKU. Never store a second, independently assignable Product ID.
CREATE TABLE customer_cart_lines (
    subject uuid NOT NULL,
    shop_id uuid NOT NULL,
    sku_id uuid NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 999),
    observed_unit_price bigint CHECK (observed_unit_price BETWEEN 0 AND 999999999999),
    PRIMARY KEY (subject, shop_id, sku_id),
    FOREIGN KEY (subject, shop_id) REFERENCES customer_carts(subject, shop_id) ON DELETE RESTRICT,
    FOREIGN KEY (shop_id, sku_id) REFERENCES skus(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE customer_cart_imports (
    subject uuid NOT NULL,
    shop_id uuid NOT NULL,
    import_id uuid NOT NULL,
    payload text NOT NULL,
    resulting_version bigint NOT NULL CHECK (resulting_version > 0),
    PRIMARY KEY (subject, shop_id, import_id),
    FOREIGN KEY (subject, shop_id) REFERENCES customer_carts(subject, shop_id) ON DELETE RESTRICT
);

CREATE FUNCTION protect_cart_import() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Cart imports are immutable' USING ERRCODE='23514';
END;
$$;
CREATE TRIGGER customer_cart_imports_immutable BEFORE UPDATE OR DELETE ON customer_cart_imports
    FOR EACH ROW EXECUTE FUNCTION protect_cart_import();
