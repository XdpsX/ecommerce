INSERT INTO permissions (id, code, audience) VALUES
    ('c79ba466-fcf9-495d-8afa-c7cee43e1d91', 'order:read', 'ecommerce-api'),
    ('68e14ac9-138b-4671-9717-6902ecad7d66', 'order:create', 'ecommerce-api'),
    ('502270ce-1181-47e0-bac4-e127dcad6f09', 'order:write', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SHOP_OWNER'
    AND p.audience = 'ecommerce-api'
    AND p.code IN ('order:create', 'order:read', 'order:write');
