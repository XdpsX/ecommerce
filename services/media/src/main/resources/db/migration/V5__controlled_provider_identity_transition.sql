CREATE TABLE media_provider_identity_transition_audit (
    transition_id UUID PRIMARY KEY,
    transaction_id BIGINT NOT NULL,
    media_id UUID NOT NULL REFERENCES media_assets(id),
    operator_id UUID NOT NULL,
    manifest_hash CHAR(64) NOT NULL CHECK (manifest_hash ~ '^[0-9a-f]{64}$'),
    target_fingerprint CHAR(64) NOT NULL CHECK (target_fingerprint ~ '^[0-9a-f]{64}$'),
    expected_version BIGINT NOT NULL,
    old_public_id VARCHAR(255) NOT NULL,
    old_asset_id VARCHAR(128) NOT NULL,
    old_delivery_type VARCHAR(32) NOT NULL CHECK (old_delivery_type = 'authenticated'),
    new_public_id VARCHAR(255) NOT NULL CHECK (new_public_id LIKE 'migration/catalog/%'),
    new_asset_id VARCHAR(128) NOT NULL,
    new_delivery_type VARCHAR(32) NOT NULL CHECK (new_delivery_type = 'upload'),
    old_media_type VARCHAR(32) NOT NULL,
    old_byte_size BIGINT NOT NULL,
    old_width INTEGER NOT NULL,
    old_height INTEGER NOT NULL,
    new_media_type VARCHAR(32) NOT NULL CHECK (new_media_type IN ('image/jpeg', 'image/png')),
    new_byte_size BIGINT NOT NULL CHECK (new_byte_size BETWEEN 1 AND 4194304),
    new_width INTEGER NOT NULL CHECK (new_width BETWEEN 1 AND 10000),
    new_height INTEGER NOT NULL CHECK (new_height BETWEEN 1 AND 10000),
    switched_version BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    switched_at TIMESTAMPTZ,
    UNIQUE (transaction_id, media_id),
    CHECK ((switched_version IS NULL) = (switched_at IS NULL))
);

CREATE INDEX media_provider_transition_media_idx
    ON media_provider_identity_transition_audit(media_id, created_at DESC);

DROP TRIGGER media_assets_scope_immutable ON media_assets;
CREATE TRIGGER media_assets_scope_immutable
    BEFORE UPDATE OF scope_type, shop_id, expected_resource_type, expected_delivery_type,
        provider_public_id, provider_asset_id, media_type, byte_size, width, height
    ON media_assets
    FOR EACH ROW EXECUTE FUNCTION prevent_media_scope_rewrite();

CREATE OR REPLACE FUNCTION prevent_media_scope_rewrite() RETURNS trigger AS $$
DECLARE
    authorized_transition BOOLEAN;
    upload_completion BOOLEAN;
BEGIN
    IF OLD.scope_type IS NOT NULL
       AND (NEW.scope_type IS DISTINCT FROM OLD.scope_type OR NEW.shop_id IS DISTINCT FROM OLD.shop_id
            OR NEW.expected_resource_type IS DISTINCT FROM OLD.expected_resource_type) THEN
        RAISE EXCEPTION 'media ownership and resource identity are immutable';
    END IF;

    IF OLD.scope_type IS NOT NULL
       AND (NEW.expected_delivery_type IS DISTINCT FROM OLD.expected_delivery_type
            OR NEW.provider_public_id IS DISTINCT FROM OLD.provider_public_id
            OR NEW.provider_asset_id IS DISTINCT FROM OLD.provider_asset_id
            OR NEW.media_type IS DISTINCT FROM OLD.media_type
            OR NEW.byte_size IS DISTINCT FROM OLD.byte_size
            OR NEW.width IS DISTINCT FROM OLD.width
            OR NEW.height IS DISTINCT FROM OLD.height) THEN
        upload_completion := OLD.status = 'UPLOADING'
            AND NEW.status = 'READY'
            AND OLD.provider_public_id = NEW.provider_public_id
            AND OLD.expected_delivery_type = NEW.expected_delivery_type
            AND OLD.provider_asset_id IS NULL
            AND NEW.provider_asset_id IS NOT NULL;
        IF NOT upload_completion THEN
            SELECT EXISTS (
            SELECT 1
            FROM media_provider_identity_transition_audit a
            WHERE a.transaction_id = txid_current()
              AND a.media_id = OLD.id
              AND a.expected_version = OLD.version
              AND a.old_public_id = OLD.provider_public_id
              AND a.old_asset_id = OLD.provider_asset_id
              AND a.old_delivery_type = OLD.expected_delivery_type
              AND a.new_public_id = NEW.provider_public_id
              AND a.new_asset_id = NEW.provider_asset_id
              AND a.new_delivery_type = NEW.expected_delivery_type
              AND a.old_media_type = OLD.media_type
              AND a.old_byte_size = OLD.byte_size
              AND a.old_width = OLD.width
              AND a.old_height = OLD.height
              AND a.new_media_type = NEW.media_type
              AND a.new_byte_size = NEW.byte_size
              AND a.new_width = NEW.width
              AND a.new_height = NEW.height
            ) INTO authorized_transition;
            IF NOT authorized_transition THEN
                RAISE EXCEPTION 'media provider identity can change only through a reviewed maintenance transition';
            END IF;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION apply_media_provider_identity_transition(
    p_transition_id UUID,
    p_media_id UUID,
    p_expected_version BIGINT,
    p_old_public_id VARCHAR,
    p_old_asset_id VARCHAR,
    p_new_public_id VARCHAR,
    p_new_asset_id VARCHAR,
    p_new_media_type VARCHAR,
    p_new_byte_size BIGINT,
    p_new_width INTEGER,
    p_new_height INTEGER,
    p_operator_id UUID,
    p_manifest_hash CHAR(64),
    p_target_fingerprint CHAR(64)
) RETURNS BIGINT
LANGUAGE plpgsql
AS $$
DECLARE
    current_asset media_assets%ROWTYPE;
    next_version BIGINT;
BEGIN
    SELECT * INTO current_asset
    FROM media_assets
    WHERE id = p_media_id
    FOR UPDATE;

    IF NOT FOUND
       OR current_asset.status <> 'READY'
       OR current_asset.scope_type <> 'PLATFORM'
       OR current_asset.expected_resource_type <> 'image'
       OR current_asset.expected_delivery_type <> 'authenticated'
       OR current_asset.version <> p_expected_version
       OR current_asset.provider_public_id <> p_old_public_id
       OR current_asset.provider_asset_id <> p_old_asset_id THEN
        RAISE EXCEPTION 'media transition source changed or is not an approved READY platform image';
    END IF;

    IF p_new_public_id NOT LIKE 'migration/catalog/%'
       OR p_new_asset_id IS NULL OR p_new_asset_id = ''
       OR p_new_media_type NOT IN ('image/jpeg', 'image/png')
       OR p_new_byte_size NOT BETWEEN 1 AND 4194304
       OR p_new_width NOT BETWEEN 1 AND 10000
       OR p_new_height NOT BETWEEN 1 AND 10000 THEN
        RAISE EXCEPTION 'media transition destination is invalid';
    END IF;

    INSERT INTO media_provider_identity_transition_audit (
        transition_id, transaction_id, media_id, operator_id, manifest_hash, target_fingerprint,
        expected_version, old_public_id, old_asset_id, old_delivery_type,
        new_public_id, new_asset_id, new_delivery_type,
        old_media_type, old_byte_size, old_width, old_height,
        new_media_type, new_byte_size, new_width, new_height
    ) VALUES (
        p_transition_id, txid_current(), p_media_id, p_operator_id, p_manifest_hash, p_target_fingerprint,
        p_expected_version, current_asset.provider_public_id, current_asset.provider_asset_id,
        current_asset.expected_delivery_type,
        p_new_public_id, p_new_asset_id, 'upload',
        current_asset.media_type, current_asset.byte_size, current_asset.width, current_asset.height,
        p_new_media_type, p_new_byte_size, p_new_width, p_new_height
    );

    UPDATE media_assets
    SET provider_public_id = p_new_public_id,
        provider_asset_id = p_new_asset_id,
        expected_delivery_type = 'upload',
        media_type = p_new_media_type,
        byte_size = p_new_byte_size,
        width = p_new_width,
        height = p_new_height,
        version = version + 1,
        updated_at = clock_timestamp()
    WHERE id = p_media_id
      AND version = p_expected_version
      AND provider_public_id = p_old_public_id
      AND provider_asset_id = p_old_asset_id
    RETURNING version INTO next_version;

    IF next_version IS NULL THEN
        RAISE EXCEPTION 'media transition compare-and-set failed';
    END IF;

    UPDATE media_provider_identity_transition_audit
    SET switched_version = next_version, switched_at = clock_timestamp()
    WHERE transition_id = p_transition_id;
    RETURN next_version;
END;
$$;

REVOKE ALL ON FUNCTION apply_media_provider_identity_transition(
    UUID, UUID, BIGINT, VARCHAR, VARCHAR, VARCHAR, VARCHAR, VARCHAR, BIGINT, INTEGER, INTEGER, UUID, CHAR, CHAR
) FROM PUBLIC;
