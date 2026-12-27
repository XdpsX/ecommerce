INSERT INTO roles (id, code) VALUES ('35991ee6-e13e-47df-a7cb-6e51912b2ba2', 'CUSTOMER');
INSERT INTO permissions (id, code, audience) VALUES
    ('043adb14-460a-46ed-8288-b46f51b975cf', 'cart:read', 'storefront-api'),
    ('561cc837-bc65-4af5-bc12-9ce16afaf7b3', 'cart:write', 'storefront-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code = 'CUSTOMER' AND p.audience = 'storefront-api' AND p.code IN ('cart:read', 'cart:write');
