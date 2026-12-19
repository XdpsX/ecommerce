ALTER TABLE categories
    ADD COLUMN image_url TEXT,
    ADD COLUMN image_thumbnail_url TEXT,
    ADD COLUMN image_preview_url TEXT,
    ADD CONSTRAINT categories_image_delivery_complete CHECK (
        (image_url IS NULL AND image_thumbnail_url IS NULL AND image_preview_url IS NULL)
        OR (image_url IS NOT NULL AND image_thumbnail_url IS NOT NULL AND image_preview_url IS NOT NULL)
    ),
    ADD CONSTRAINT categories_image_delivery_https CHECK (
        image_url IS NULL OR (image_url LIKE 'https://%' AND image_thumbnail_url LIKE 'https://%' AND image_preview_url LIKE 'https://%')
    );

ALTER TABLE brands
    ADD COLUMN logo_url TEXT,
    ADD COLUMN logo_thumbnail_url TEXT,
    ADD COLUMN logo_preview_url TEXT,
    ADD CONSTRAINT brands_logo_delivery_complete CHECK (
        (logo_url IS NULL AND logo_thumbnail_url IS NULL AND logo_preview_url IS NULL)
        OR (logo_url IS NOT NULL AND logo_thumbnail_url IS NOT NULL AND logo_preview_url IS NOT NULL)
    ),
    ADD CONSTRAINT brands_logo_delivery_https CHECK (
        logo_url IS NULL OR (logo_url LIKE 'https://%' AND logo_thumbnail_url LIKE 'https://%' AND logo_preview_url LIKE 'https://%')
    );
