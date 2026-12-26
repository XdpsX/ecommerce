ALTER TABLE products DROP CONSTRAINT products_publication_status_valid;
ALTER TABLE products ADD CONSTRAINT products_publication_status_valid
    CHECK (publication_status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'));

CREATE TABLE product_gallery_entries (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    media_id uuid NOT NULL,
    position integer NOT NULL,
    url text NOT NULL,
    thumbnail_url text NOT NULL,
    preview_url text NOT NULL,
    CONSTRAINT product_gallery_media_unique UNIQUE (media_id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT product_gallery_product_id_unique UNIQUE (product_id, id),
    CONSTRAINT product_gallery_position_unique UNIQUE (product_id, position) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT product_gallery_position_valid CHECK (position BETWEEN 0 AND 9)
);

CREATE FUNCTION prevent_product_gallery_identity_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.product_id IS DISTINCT FROM OLD.product_id THEN
        RAISE EXCEPTION 'Gallery identity is immutable' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER product_gallery_immutable_identity
    BEFORE UPDATE ON product_gallery_entries
    FOR EACH ROW EXECUTE FUNCTION prevent_product_gallery_identity_mutation();

ALTER TABLE skus ADD COLUMN image_gallery_entry_id uuid;
ALTER TABLE skus ADD CONSTRAINT skus_product_gallery_entry_fk
    FOREIGN KEY (product_id, image_gallery_entry_id) REFERENCES product_gallery_entries(product_id, id);
CREATE INDEX skus_gallery_entry_idx ON skus(image_gallery_entry_id) WHERE image_gallery_entry_id IS NOT NULL;
