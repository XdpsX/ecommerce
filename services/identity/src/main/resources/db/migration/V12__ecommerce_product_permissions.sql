INSERT INTO permissions (id, code, audience) VALUES
    ('a15bb13f-7ae0-4e33-a847-25316a6a7606', 'product:read', 'ecommerce-api'),
    ('a15bb13f-7ae0-4e33-a847-25316a6a7607', 'product:write', 'ecommerce-api'),
    ('a15bb13f-7ae0-4e33-a847-25316a6a7608', 'catalog-lookup:read', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SHOP_OWNER'
    AND p.audience = 'ecommerce-api'
    AND p.code IN ('product:read', 'product:write', 'catalog-lookup:read');
