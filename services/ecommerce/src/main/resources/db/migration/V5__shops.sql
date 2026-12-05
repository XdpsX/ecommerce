CREATE TABLE shops (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    description VARCHAR(4000),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT shops_slug_unique UNIQUE (slug),
    CONSTRAINT shops_name_length CHECK (char_length(name) BETWEEN 1 AND 100),
    CONSTRAINT shops_name_trimmed CHECK (name = btrim(name)),
    CONSTRAINT shops_name_nfc CHECK (name = normalize(name, NFC)),
    CONSTRAINT shops_slug_valid CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT shops_description_length CHECK (description IS NULL OR char_length(description) <= 4000),
    CONSTRAINT shops_currency_vnd CHECK (currency = 'VND'),
    CONSTRAINT shops_status_valid CHECK (status IN ('PENDING', 'ACTIVE')),
    CONSTRAINT shops_visibility_valid CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    CONSTRAINT shops_version_nonnegative CHECK (version >= 0)
);

CREATE INDEX shops_owner_id_idx ON shops(owner_id);
CREATE INDEX shops_registry_order_idx ON shops(created_at DESC, id ASC);

CREATE FUNCTION prevent_shop_identity_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id IS DISTINCT FROM OLD.id
        OR NEW.owner_id IS DISTINCT FROM OLD.owner_id
        OR NEW.currency IS DISTINCT FROM OLD.currency
        OR NEW.created_at IS DISTINCT FROM OLD.created_at
        OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'immutable Shop fields cannot be changed' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER shops_immutable_identity
    BEFORE UPDATE ON shops
    FOR EACH ROW EXECUTE FUNCTION prevent_shop_identity_mutation();
