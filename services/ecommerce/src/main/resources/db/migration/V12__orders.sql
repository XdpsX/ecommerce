CREATE TABLE orders (
    shop_id uuid NOT NULL REFERENCES shops(id) ON DELETE RESTRICT,
    id uuid NOT NULL,
    source text NOT NULL DEFAULT 'BACKOFFICE_API' CHECK (source = 'BACKOFFICE_API'),
    currency text NOT NULL CHECK (currency = 'VND'),
    recipient_name varchar(100) NOT NULL CHECK (recipient_name <> ''),
    phone varchar(32) NOT NULL CHECK (phone <> ''),
    address varchar(500) NOT NULL CHECK (address <> ''),
    note varchar(500),
    total numeric(20,0) NOT NULL CHECK (total BETWEEN 0 AND 50::numeric * 999 * 999999999999),
    priced_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL,
    updated_by uuid NOT NULL,
    status text NOT NULL DEFAULT 'PLACED',
    payment_status text NOT NULL DEFAULT 'UNCOLLECTED',
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT orders_pk PRIMARY KEY (shop_id, id),
    CHECK ((status = 'PLACED' AND version = 0 AND payment_status = 'UNCOLLECTED')
        OR (status = 'CONFIRMED' AND version = 1 AND payment_status = 'UNCOLLECTED')
        OR (status = 'SHIPPED' AND version = 2 AND payment_status = 'UNCOLLECTED')
        OR (status = 'DELIVERED' AND version = 3 AND payment_status = 'COLLECTED')
        OR (status = 'CANCELLED' AND version IN (1,2) AND payment_status = 'VOIDED'))
);

CREATE INDEX orders_recent ON orders(shop_id, created_at DESC, id ASC);
CREATE INDEX orders_by_status ON orders(shop_id, status, created_at, id);

CREATE TABLE order_lines (
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    position integer NOT NULL CHECK (position BETWEEN 0 AND 49),
    sku_id uuid NOT NULL,
    product_id uuid NOT NULL,
    product_name varchar(200) NOT NULL,
    sku_code varchar(64) NOT NULL,
    selections jsonb NOT NULL CHECK (jsonb_typeof(selections) = 'array'),
    unit_price numeric(12,0) NOT NULL CHECK (unit_price >= 0),
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 999),
    line_total numeric(20,0) NOT NULL CHECK (line_total = unit_price * quantity),
    PRIMARY KEY (shop_id, order_id, sku_id),
    UNIQUE (shop_id, order_id, position),
    FOREIGN KEY (shop_id, order_id) REFERENCES orders(shop_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (shop_id, sku_id) REFERENCES skus(shop_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (shop_id, product_id) REFERENCES products(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE order_commands (
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    command_id uuid NOT NULL,
    action text NOT NULL,
    expected_version bigint,
    resulting_version bigint NOT NULL,
    from_status text,
    from_payment_status text,
    status text NOT NULL,
    payment_status text NOT NULL,
    actor_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    carrier varchar(100),
    tracking varchar(100),
    reason varchar(500),
    PRIMARY KEY (shop_id, order_id, command_id),
    UNIQUE (shop_id, order_id, resulting_version),
    FOREIGN KEY (shop_id, order_id) REFERENCES orders(shop_id, id) ON DELETE RESTRICT,
    CHECK ((action = 'PLACE' AND command_id = order_id AND expected_version IS NULL
        AND resulting_version = 0 AND from_status IS NULL AND from_payment_status IS NULL
        AND status = 'PLACED' AND payment_status = 'UNCOLLECTED')
        OR (action <> 'PLACE' AND command_id <> order_id AND expected_version IS NOT NULL
        AND resulting_version = expected_version + 1 AND from_status IS NOT NULL
        AND expected_version = CASE from_status WHEN 'PLACED' THEN 0 WHEN 'CONFIRMED' THEN 1 WHEN 'SHIPPED' THEN 2 END
        AND from_payment_status IS NOT DISTINCT FROM 'UNCOLLECTED'
        AND ((action = 'CONFIRM' AND from_status = 'PLACED' AND status = 'CONFIRMED' AND payment_status = 'UNCOLLECTED')
          OR (action = 'SHIP' AND from_status = 'CONFIRMED' AND status = 'SHIPPED' AND payment_status = 'UNCOLLECTED')
          OR (action = 'DELIVER' AND from_status = 'SHIPPED' AND status = 'DELIVERED' AND payment_status = 'COLLECTED')
          OR (action = 'CANCEL' AND from_status IN ('PLACED','CONFIRMED') AND status = 'CANCELLED' AND payment_status = 'VOIDED')))),
    CHECK (action = 'SHIP' OR (carrier IS NULL AND tracking IS NULL)),
    CHECK ((action = 'CANCEL') = (reason IS NOT NULL) AND reason IS DISTINCT FROM '')
);

CREATE FUNCTION protect_order_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'orders' AND TG_OP = 'UPDATE' THEN
        IF NEW.version = OLD.version + 1
            AND (to_jsonb(NEW) - ARRAY['status','payment_status','version','updated_at','updated_by'])
                = (to_jsonb(OLD) - ARRAY['status','payment_status','version','updated_at','updated_by'])
            AND OLD.status IN ('PLACED','CONFIRMED','SHIPPED') THEN
            RETURN NEW;
        END IF;
    END IF;
    RAISE EXCEPTION 'Order history is immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER orders_protected BEFORE UPDATE OR DELETE ON orders
    FOR EACH ROW EXECUTE FUNCTION protect_order_history();
CREATE TRIGGER order_lines_immutable BEFORE UPDATE OR DELETE ON order_lines
    FOR EACH ROW EXECUTE FUNCTION protect_order_history();
CREATE TRIGGER order_commands_immutable BEFORE UPDATE OR DELETE ON order_commands
    FOR EACH ROW EXECUTE FUNCTION protect_order_history();

ALTER TABLE inventory_order_allocations ADD FOREIGN KEY (shop_id, order_id, sku_id)
    REFERENCES order_lines(shop_id, order_id, sku_id) ON DELETE RESTRICT;
ALTER TABLE inventory_order_events ADD FOREIGN KEY (shop_id, order_id, command_id)
    REFERENCES order_commands(shop_id, order_id, command_id) ON DELETE RESTRICT;
