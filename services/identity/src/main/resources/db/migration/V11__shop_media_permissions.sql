INSERT INTO permissions (id, code, audience) VALUES
    ('cb5dc2ae-762f-4588-8b1f-46d311bc1101', 'shop-media:read', 'media-api'),
    ('cb5dc2ae-762f-4588-8b1f-46d311bc1102', 'shop-media:upload', 'media-api'),
    ('cb5dc2ae-762f-4588-8b1f-46d311bc1103', 'shop-media:delete', 'media-api');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SHOP_OWNER' AND p.audience = 'media-api' AND p.code LIKE 'shop-media:%';
