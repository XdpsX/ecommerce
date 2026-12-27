CREATE TABLE after_sales_cases (
    shop_id uuid NOT NULL,
    case_id uuid NOT NULL,
    order_id uuid NOT NULL,
    kind text NOT NULL CHECK (kind IN ('FAILED_DELIVERY','CUSTOMER_RETURN')),
    state text NOT NULL,
    version bigint NOT NULL,
    evidence_id uuid NOT NULL,
    total numeric(20,0) NOT NULL CHECK (total >= 0),
    currency text NOT NULL CHECK (currency = 'VND'),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT after_sales_cases_pk PRIMARY KEY (shop_id,case_id),
    UNIQUE (shop_id,case_id,order_id),
    FOREIGN KEY (shop_id,order_id,evidence_id) REFERENCES order_commands(shop_id,order_id,command_id),
    CHECK ((state='OPEN' AND version=0)
        OR (state='CANCELLED' AND version=1)
        OR (state='RECEIVED' AND version=1 AND kind='CUSTOMER_RETURN' AND total>0)
        OR (state='CLOSED' AND version=CASE WHEN kind='CUSTOMER_RETURN' AND total>0 THEN 2 ELSE 1 END))
);
CREATE UNIQUE INDEX after_sales_active ON after_sales_cases(shop_id,order_id) WHERE state <> 'CANCELLED';
CREATE INDEX after_sales_recent ON after_sales_cases(shop_id,created_at DESC,case_id);

CREATE TABLE after_sales_commands (
    shop_id uuid NOT NULL,
    command_id uuid NOT NULL,
    case_id uuid NOT NULL,
    order_id uuid NOT NULL,
    action text NOT NULL,
    resulting_version bigint NOT NULL,
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload)='object'),
    receipt jsonb NOT NULL CHECK (jsonb_typeof(receipt)='object'),
    CONSTRAINT after_sales_commands_pk PRIMARY KEY (shop_id,command_id),
    UNIQUE (shop_id,case_id,resulting_version),
    UNIQUE (shop_id,case_id,order_id,command_id,action),
    FOREIGN KEY (shop_id,case_id,order_id) REFERENCES after_sales_cases(shop_id,case_id,order_id),
    CHECK ((command_id=case_id AND action='OPEN' AND resulting_version=0)
        OR (command_id<>case_id AND action IN ('CANCEL','RECEIVE') AND resulting_version=1)
        OR (command_id<>case_id AND action='RECORD_REFUND' AND resulting_version=2))
);

CREATE TABLE after_sales_inspections (
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    case_id uuid NOT NULL,
    command_id uuid NOT NULL,
    action text NOT NULL DEFAULT 'RECEIVE' CHECK (action='RECEIVE'),
    sku_id uuid NOT NULL,
    received_quantity integer NOT NULL CHECK (received_quantity BETWEEN 1 AND 999),
    restock_quantity integer NOT NULL CHECK (restock_quantity BETWEEN 0 AND received_quantity),
    PRIMARY KEY (shop_id,case_id,sku_id),
    UNIQUE (shop_id,case_id,order_id,command_id,sku_id,restock_quantity),
    FOREIGN KEY (shop_id,order_id,sku_id) REFERENCES order_lines(shop_id,order_id,sku_id),
    FOREIGN KEY (shop_id,case_id,order_id,command_id,action)
        REFERENCES after_sales_commands(shop_id,case_id,order_id,command_id,action)
);

CREATE TABLE inventory_return_events (
    shop_id uuid NOT NULL,
    order_id uuid NOT NULL,
    case_id uuid NOT NULL,
    command_id uuid NOT NULL,
    sku_id uuid NOT NULL,
    quantity integer NOT NULL CHECK (quantity>0),
    quantity_before integer NOT NULL,
    quantity_after integer NOT NULL CHECK (quantity_after::bigint=quantity_before::bigint+quantity),
    reserved integer NOT NULL CHECK (reserved BETWEEN 0 AND quantity_before),
    version_after bigint NOT NULL CHECK (version_after>1),
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    PRIMARY KEY (shop_id,case_id,sku_id),
    UNIQUE (sku_id,version_after),
    FOREIGN KEY (shop_id,sku_id) REFERENCES inventory_balances(shop_id,sku_id),
    FOREIGN KEY (shop_id,case_id,order_id,command_id,sku_id,quantity)
        REFERENCES after_sales_inspections(shop_id,case_id,order_id,command_id,sku_id,restock_quantity)
);

CREATE FUNCTION protect_after_sales() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME='after_sales_cases' AND TG_OP='UPDATE' THEN
        IF NEW.version=OLD.version+1 AND
            ((OLD.state='OPEN' AND NEW.state IN ('CANCELLED','RECEIVED','CLOSED'))
                OR (OLD.state='RECEIVED' AND NEW.state='CLOSED'))
            AND (to_jsonb(NEW)-ARRAY['state','version','updated_at']) =
                (to_jsonb(OLD)-ARRAY['state','version','updated_at']) THEN
            RETURN NEW;
        END IF;
    END IF;
    RAISE EXCEPTION 'After-sales history is immutable' USING ERRCODE='23514';
END;
$$;
CREATE TRIGGER after_sales_cases_protected BEFORE UPDATE OR DELETE ON after_sales_cases
    FOR EACH ROW EXECUTE FUNCTION protect_after_sales();
CREATE TRIGGER after_sales_commands_protected BEFORE UPDATE OR DELETE ON after_sales_commands
    FOR EACH ROW EXECUTE FUNCTION protect_after_sales();
CREATE TRIGGER after_sales_inspections_protected BEFORE UPDATE OR DELETE ON after_sales_inspections
    FOR EACH ROW EXECUTE FUNCTION protect_after_sales();
CREATE TRIGGER inventory_return_events_protected BEFORE UPDATE OR DELETE ON inventory_return_events
    FOR EACH ROW EXECUTE FUNCTION protect_after_sales();
