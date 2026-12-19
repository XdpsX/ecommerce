ALTER TABLE media_assets
    ADD COLUMN scope_type VARCHAR(16),
    ADD COLUMN shop_id UUID,
    ADD COLUMN expected_resource_type VARCHAR(16),
    ADD COLUMN expected_delivery_type VARCHAR(32);

ALTER TABLE media_upload_intents
    ADD COLUMN scope_type VARCHAR(16),
    ADD COLUMN shop_id UUID,
    ADD COLUMN expected_resource_type VARCHAR(16),
    ADD COLUMN expected_delivery_type VARCHAR(32),
    ADD COLUMN discovery_delivery_type VARCHAR(32);

ALTER TABLE media_upload_discovered_objects
    DROP CONSTRAINT media_upload_discovered_objects_delivery_type_check;

ALTER TABLE media_upload_discovered_objects
    ADD CONSTRAINT media_upload_discovered_objects_delivery_type_check
        CHECK (delivery_type IN ('upload', 'authenticated'));

DO $$
DECLARE
    old_identity_constraint TEXT;
BEGIN
    SELECT conname INTO old_identity_constraint
    FROM pg_constraint
    WHERE conrelid = 'media_upload_discovered_objects'::regclass
      AND contype = 'u'
      AND pg_get_constraintdef(oid) = 'UNIQUE (intent_id, resource_type, public_id)';
    IF old_identity_constraint IS NULL THEN
        RAISE EXCEPTION 'Expected legacy discovered-object identity constraint is missing';
    END IF;
    EXECUTE format('ALTER TABLE media_upload_discovered_objects DROP CONSTRAINT %I', old_identity_constraint);
END;
$$;

ALTER TABLE media_upload_discovered_objects
    ADD CONSTRAINT media_upload_discovered_objects_intent_identity_key
        UNIQUE (intent_id, resource_type, delivery_type, public_id);

CREATE FUNCTION prevent_media_scope_rewrite() RETURNS trigger AS $$
BEGIN
    IF OLD.scope_type IS NOT NULL
       AND (NEW.scope_type IS DISTINCT FROM OLD.scope_type OR NEW.shop_id IS DISTINCT FROM OLD.shop_id
            OR NEW.expected_resource_type IS DISTINCT FROM OLD.expected_resource_type
            OR NEW.expected_delivery_type IS DISTINCT FROM OLD.expected_delivery_type) THEN
        RAISE EXCEPTION 'media ownership and provider identity are immutable';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER media_assets_scope_immutable
    BEFORE UPDATE OF scope_type, shop_id, expected_resource_type, expected_delivery_type ON media_assets
    FOR EACH ROW EXECUTE FUNCTION prevent_media_scope_rewrite();

CREATE TRIGGER media_upload_intents_scope_immutable
    BEFORE UPDATE OF scope_type, shop_id, expected_resource_type, expected_delivery_type ON media_upload_intents
    FOR EACH ROW EXECUTE FUNCTION prevent_media_scope_rewrite();
