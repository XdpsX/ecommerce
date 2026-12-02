INSERT INTO permissions (id, code, audience) VALUES
    ('9f861b94-71b2-4e2e-84a4-083379a1e901', 'variant-option:read', 'ecommerce-api'),
    ('d8dd4d5d-2cbc-4013-a38e-4411222a0902', 'variant-option:write', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SUPER_ADMIN' AND p.audience = 'ecommerce-api' AND p.code LIKE 'variant-option:%';
