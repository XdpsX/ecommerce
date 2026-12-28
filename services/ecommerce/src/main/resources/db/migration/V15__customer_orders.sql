ALTER TABLE orders
    ADD COLUMN customer_subject uuid,
    ADD COLUMN checkout_cart_version bigint,
    DROP CONSTRAINT orders_source_check,
    ADD CONSTRAINT orders_source_check CHECK (
        (source = 'BACKOFFICE_API' AND customer_subject IS NULL AND checkout_cart_version IS NULL)
        OR (source = 'STOREFRONT_CART' AND customer_subject IS NOT NULL
            AND checkout_cart_version IS NOT NULL AND checkout_cart_version >= 0)
    );

CREATE UNIQUE INDEX orders_checkout_unique ON orders(customer_subject, shop_id, checkout_cart_version)
    WHERE customer_subject IS NOT NULL;
CREATE INDEX orders_customer_recent ON orders(customer_subject, created_at DESC, shop_id, id)
    WHERE customer_subject IS NOT NULL;
