DO $$
DECLARE
    unknown_assets BIGINT;
    unknown_intents BIGINT;
    mismatched_links BIGINT;
BEGIN
    SELECT COUNT(*) INTO unknown_assets FROM media_assets
    WHERE scope_type IS NULL OR expected_resource_type IS NULL OR expected_delivery_type IS NULL
       OR NOT ((scope_type = 'PLATFORM' AND shop_id IS NULL) OR (scope_type = 'SHOP' AND shop_id IS NOT NULL));
    SELECT COUNT(*) INTO unknown_intents FROM media_upload_intents
    WHERE scope_type IS NULL OR expected_resource_type IS NULL OR expected_delivery_type IS NULL
       OR discovery_delivery_type IS NULL
       OR NOT ((scope_type = 'PLATFORM' AND shop_id IS NULL) OR (scope_type = 'SHOP' AND shop_id IS NOT NULL));
    SELECT COUNT(*) INTO mismatched_links FROM media_upload_intents i JOIN media_assets a ON a.id = i.media_id
    WHERE i.scope_type IS DISTINCT FROM a.scope_type OR i.shop_id IS DISTINCT FROM a.shop_id;
    IF unknown_assets <> 0 OR unknown_intents <> 0 OR mismatched_links <> 0 THEN
        RAISE EXCEPTION 'Media classification incomplete: assets=%, intents=%, scope mismatches=%',
            unknown_assets, unknown_intents, mismatched_links;
    END IF;
END;
$$;

ALTER TABLE media_assets
    ALTER COLUMN scope_type SET NOT NULL,
    ALTER COLUMN expected_resource_type SET NOT NULL,
    ALTER COLUMN expected_delivery_type SET NOT NULL,
    ADD CONSTRAINT media_assets_scope_shape_check CHECK (
        (scope_type = 'PLATFORM' AND shop_id IS NULL) OR (scope_type = 'SHOP' AND shop_id IS NOT NULL)),
    ADD CONSTRAINT media_assets_expected_identity_check CHECK (
        expected_resource_type IN ('image', 'raw', 'video') AND expected_delivery_type IN ('upload', 'authenticated'));

ALTER TABLE media_upload_intents
    ALTER COLUMN scope_type SET NOT NULL,
    ALTER COLUMN expected_resource_type SET NOT NULL,
    ALTER COLUMN expected_delivery_type SET NOT NULL,
    ALTER COLUMN discovery_delivery_type SET NOT NULL,
    ADD CONSTRAINT media_upload_intents_scope_shape_check CHECK (
        (scope_type = 'PLATFORM' AND shop_id IS NULL) OR (scope_type = 'SHOP' AND shop_id IS NOT NULL)),
    ADD CONSTRAINT media_upload_intents_expected_identity_check CHECK (
        expected_resource_type IN ('image', 'raw', 'video') AND expected_delivery_type IN ('upload', 'authenticated')),
    ADD CONSTRAINT media_upload_intents_discovery_delivery_check CHECK (
        discovery_delivery_type IN ('upload', 'authenticated'));

CREATE FUNCTION enforce_media_intent_asset_scope() RETURNS trigger AS $$
DECLARE
    asset_scope VARCHAR(16);
    asset_shop UUID;
BEGIN
    IF NEW.media_id IS NULL THEN RETURN NEW; END IF;
    SELECT scope_type, shop_id INTO asset_scope, asset_shop FROM media_assets WHERE id = NEW.media_id;
    IF asset_scope IS DISTINCT FROM NEW.scope_type OR asset_shop IS DISTINCT FROM NEW.shop_id THEN
        RAISE EXCEPTION 'media intent and asset scopes differ';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER media_intent_asset_scope_matches
    AFTER INSERT OR UPDATE ON media_upload_intents
    DEFERRABLE INITIALLY IMMEDIATE FOR EACH ROW EXECUTE FUNCTION enforce_media_intent_asset_scope();
