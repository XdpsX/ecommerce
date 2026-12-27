INSERT INTO permissions (id, code, audience) VALUES
    ('a743b780-fcf9-495d-8afa-c7cee43e1d91', 'after-sales:read', 'ecommerce-api'),
    ('b276cd88-1181-47e0-bac4-e127dcad6f09', 'after-sales:write', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SHOP_OWNER'
    AND p.audience = 'ecommerce-api'
    AND p.code IN ('after-sales:read', 'after-sales:write');
