DO $$
BEGIN
    IF current_setting('server_version_num')::integer < 180000 THEN
        RAISE EXCEPTION 'Brand name identity requires PostgreSQL 18 or newer';
    END IF;
    IF current_setting('server_encoding') <> 'UTF8' THEN
        RAISE EXCEPTION 'Brand name identity requires a UTF8 database';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_collation WHERE collname = 'pg_unicode_fast') THEN
        RAISE EXCEPTION 'Brand name identity requires the PostgreSQL pg_unicode_fast collation';
    END IF;
END $$;

CREATE TABLE brands (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    description VARCHAR(4000),
    logo_asset_id UUID,
    status VARCHAR(16) NOT NULL DEFAULT 'INACTIVE',
    visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT brands_name_valid CHECK (
        name = normalize(btrim(name), NFC) AND char_length(name) BETWEEN 1 AND 100
    ),
    CONSTRAINT brands_slug_valid CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug) <= 100),
    CONSTRAINT brands_description_valid CHECK (description IS NULL OR char_length(description) <= 4000),
    CONSTRAINT brands_status_valid CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT brands_visibility_valid CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    CONSTRAINT brands_slug_unique UNIQUE (slug)
);

CREATE UNIQUE INDEX brands_name_unique
    ON brands ((normalize(casefold(normalize(btrim(name), NFC) COLLATE pg_unicode_fast), NFC) COLLATE "C"));
CREATE INDEX brands_created_idx ON brands(created_at DESC, id ASC);
