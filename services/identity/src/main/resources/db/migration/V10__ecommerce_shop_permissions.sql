INSERT INTO roles (id, code)
VALUES ('a15bb13f-7ae0-4e33-a847-25316a6a7601', 'SHOP_OWNER');

INSERT INTO permissions (id, code, audience) VALUES
    ('a15bb13f-7ae0-4e33-a847-25316a6a7602', 'shop-admin:read', 'ecommerce-api'),
    ('a15bb13f-7ae0-4e33-a847-25316a6a7603', 'shop-admin:write', 'ecommerce-api'),
    ('a15bb13f-7ae0-4e33-a847-25316a6a7604', 'shop:read', 'ecommerce-api'),
    ('a15bb13f-7ae0-4e33-a847-25316a6a7605', 'shop:write', 'ecommerce-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SUPER_ADMIN' AND p.audience = 'ecommerce-api' AND p.code LIKE 'shop-admin:%';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SHOP_OWNER' AND p.audience = 'ecommerce-api' AND p.code LIKE 'shop:%';
