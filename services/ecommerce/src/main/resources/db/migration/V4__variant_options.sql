CREATE TABLE variant_options (
    id uuid PRIMARY KEY,
    code varchar(64) COLLATE "C" NOT NULL,
    name text NOT NULL,
    status varchar(16) NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL,
    updated_by uuid NOT NULL,
    CONSTRAINT variant_options_code_unique UNIQUE (code),
    CONSTRAINT variant_options_code_format CHECK (code ~ '^[a-z][a-z0-9]*(_[a-z0-9]+)*$'),
    CONSTRAINT variant_options_name_valid CHECK (
        btrim(name) <> '' AND char_length(normalize(btrim(name), NFC)) BETWEEN 1 AND 100
    ),
    CONSTRAINT variant_options_status_valid CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT variant_options_version_nonnegative CHECK (version >= 0)
);

CREATE UNIQUE INDEX variant_options_name_unique
    ON variant_options ((normalize(casefold(normalize(btrim(name), NFC) COLLATE pg_unicode_fast), NFC) COLLATE "C"));

CREATE TABLE variant_option_values (
    id uuid PRIMARY KEY,
    option_id uuid NOT NULL REFERENCES variant_options(id) ON DELETE RESTRICT,
    code varchar(64) COLLATE "C" NOT NULL,
    name text NOT NULL,
    status varchar(16) NOT NULL,
    position integer NOT NULL,
    created_at timestamptz NOT NULL,
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL,
    updated_by uuid NOT NULL,
    CONSTRAINT variant_option_values_code_unique UNIQUE (option_id, code),
    CONSTRAINT variant_option_values_position_unique UNIQUE (option_id, position) DEFERRABLE INITIALLY IMMEDIATE,
    CONSTRAINT variant_option_values_code_format CHECK (code ~ '^[a-z][a-z0-9]*(_[a-z0-9]+)*$'),
    CONSTRAINT variant_option_values_name_valid CHECK (
        btrim(name) <> '' AND char_length(normalize(btrim(name), NFC)) BETWEEN 1 AND 100
    ),
    CONSTRAINT variant_option_values_status_valid CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT variant_option_values_position_nonnegative CHECK (position >= 0)
);

CREATE UNIQUE INDEX variant_option_values_name_unique
    ON variant_option_values (option_id, (normalize(casefold(normalize(btrim(name), NFC) COLLATE pg_unicode_fast), NFC) COLLATE "C"));

CREATE INDEX variant_options_name_sort ON variant_options
    ((normalize(casefold(normalize(name, NFC) COLLATE pg_unicode_fast), NFC) COLLATE "C"), id);
CREATE INDEX variant_option_values_option_position ON variant_option_values (option_id, position, id);
