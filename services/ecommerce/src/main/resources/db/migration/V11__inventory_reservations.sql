ALTER TABLE inventory_balances
    ADD COLUMN reserved integer NOT NULL DEFAULT 0 CHECK (reserved BETWEEN 0 AND on_hand);

-- Before versions can also represent Order effects, every P4 version must have its manual receipt.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM inventory_balances b
        LEFT JOIN (
            SELECT sku_id, version_after, quantity_after, quantity_before,
                   lag(quantity_after, 1, 0) OVER (PARTITION BY sku_id ORDER BY version_after) AS prior_quantity
            FROM inventory_adjustments
        ) a ON a.sku_id = b.sku_id
        GROUP BY b.sku_id
        HAVING count(a.sku_id) <> b.version
            OR bool_or(a.quantity_before <> a.prior_quantity) OR max(a.version_after) <> b.version
            OR bool_or(a.version_after = b.version AND a.quantity_after <> b.on_hand)
    ) THEN
        RAISE EXCEPTION 'Inventory balances and adjustment history disagree';
    END IF;
END;
$$;

-- Scoped references to order_lines and order_commands are installed with those tables in V12.
CREATE TABLE inventory_order_allocations (
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    sku_id uuid NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 999),
    state varchar(8) NOT NULL CHECK (state IN ('RESERVED', 'RELEASED', 'CONSUMED')),
    PRIMARY KEY (shop_id, order_id, sku_id),
    FOREIGN KEY (shop_id, sku_id) REFERENCES inventory_balances(shop_id, sku_id) ON DELETE RESTRICT
);

CREATE FUNCTION guard_inventory_allocation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' AND NEW.state = 'RESERVED' THEN
        RETURN NEW;
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.state = 'RESERVED' AND NEW.state IN ('RELEASED', 'CONSUMED')
        AND (NEW.shop_id, NEW.order_id, NEW.sku_id, NEW.quantity)
          = (OLD.shop_id, OLD.order_id, OLD.sku_id, OLD.quantity) THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Invalid inventory allocation transition' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER inventory_allocation_transition
    BEFORE INSERT OR UPDATE OR DELETE ON inventory_order_allocations
    FOR EACH ROW EXECUTE FUNCTION guard_inventory_allocation();

CREATE TABLE inventory_order_events (
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    command_id uuid NOT NULL,
    sku_id uuid NOT NULL,
    operation varchar(8) NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 999),
    quantity_before integer NOT NULL,
    quantity_after integer NOT NULL,
    reserved_before integer NOT NULL CHECK (reserved_before BETWEEN 0 AND quantity_before),
    reserved_after integer NOT NULL CHECK (reserved_after BETWEEN 0 AND quantity_after),
    version_after bigint NOT NULL CHECK (version_after > 1),
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    PRIMARY KEY (shop_id, order_id, command_id, sku_id),
    UNIQUE (sku_id, version_after),
    FOREIGN KEY (shop_id, order_id, sku_id)
        REFERENCES inventory_order_allocations(shop_id, order_id, sku_id) ON DELETE RESTRICT,
    CHECK ((operation = 'RESERVE' AND quantity_after = quantity_before
                AND reserved_after = reserved_before::bigint + quantity)
        OR (operation = 'RELEASE' AND quantity_after = quantity_before
                AND reserved_after = reserved_before - quantity)
        OR (operation = 'CONSUME' AND quantity_after = quantity_before - quantity
                AND reserved_after = reserved_before - quantity))
);

CREATE FUNCTION prevent_inventory_order_event_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Inventory order events are immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER inventory_order_events_immutable
    BEFORE UPDATE OR DELETE ON inventory_order_events
    FOR EACH ROW EXECUTE FUNCTION prevent_inventory_order_event_mutation();
