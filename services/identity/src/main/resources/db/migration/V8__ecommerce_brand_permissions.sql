INSERT INTO permissions (id, code, audience) VALUES
    ('7ef1f2d6-4190-4c45-b9c4-a4cd3c152604', 'brand:read', 'ecommerce-api'),
    ('1f451b62-58b1-48ee-8f79-b375c516cf3c', 'brand:write', 'ecommerce-api'),
    ('e1a2a75f-1e93-4ec0-9d05-876283c49e66', 'brand:delete', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SUPER_ADMIN' AND p.audience = 'ecommerce-api' AND p.code LIKE 'brand:%';
