INSERT INTO permissions (id, code, audience) VALUES
    ('a15bb13f-7ae0-4e33-a847-25316a6a7610', 'inventory:read', 'ecommerce-api'),
    ('a15bb13f-7ae0-4e33-a847-25316a6a7611', 'inventory:write', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SHOP_OWNER'
    AND p.audience = 'ecommerce-api'
    AND p.code IN ('inventory:read', 'inventory:write');
