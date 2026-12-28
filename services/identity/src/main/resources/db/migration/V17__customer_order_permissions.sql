INSERT INTO permissions (id, code, audience) VALUES
    ('92e4aa03-ce38-4a0d-add5-2b7c23819b6e', 'customer-order:create', 'storefront-api'),
    ('79792fb8-159c-4456-a786-8804f95fe51c', 'customer-order:read', 'storefront-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code = 'CUSTOMER' AND p.audience = 'storefront-api' AND p.code IN ('customer-order:create', 'customer-order:read');
