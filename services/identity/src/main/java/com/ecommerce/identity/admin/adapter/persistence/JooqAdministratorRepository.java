package com.ecommerce.identity.admin.adapter.persistence;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.identity.admin.application.port.AdministratorRepository;
import com.ecommerce.identity.admin.domain.Administrator;
import com.ecommerce.identity.admin.domain.Entitlements;
import com.ecommerce.identity.admin.domain.Permission;

@Repository
class JooqAdministratorRepository implements AdministratorRepository {
    private final DSLContext dsl;
    private final SpringDataAdministratorRepository administrators;

    JooqAdministratorRepository(DSLContext dsl, SpringDataAdministratorRepository administrators) {
        this.dsl = dsl;
        this.administrators = administrators;
    }

    public void lockSecurityState() {
        dsl.fetchOne("SELECT singleton_id FROM identity_security_state WHERE singleton_id = 1 FOR UPDATE")
                .get(0, Integer.class);
    }

    public Optional<Administrator> find(UUID id) {
        return administrators.findById(id).map(AdministratorEntity::toDomain);
    }

    public Optional<Administrator> findByUsername(String username) {
        return administrators.findByUsername(username).map(AdministratorEntity::toDomain);
    }

    public void lockAdministrators(List<UUID> ids) {
        ids.stream()
                .distinct()
                .sorted()
                .forEach(id -> dsl.fetch("SELECT id FROM administrators WHERE id = ? FOR UPDATE", id));
    }

    public Entitlements entitlements(UUID administratorId) {
        Set<String> roles = Set.copyOf(dsl.fetch(
                        "SELECT r.code FROM roles r JOIN administrator_roles ar ON ar.role_id = r.id "
                                + "WHERE ar.administrator_id = ? ORDER BY r.code",
                        administratorId)
                .getValues(0, String.class));
        Set<Permission> permissions = Set.copyOf(dsl.fetch(
                        "SELECT DISTINCT p.code, p.audience FROM permissions p "
                                + "JOIN role_permissions rp ON rp.permission_id = p.id "
                                + "JOIN administrator_roles ar ON ar.role_id = rp.role_id "
                                + "WHERE ar.administrator_id = ? ORDER BY p.audience, p.code",
                        administratorId)
                .map(record -> new Permission(record.get("code", String.class), record.get("audience", String.class))));
        return new Entitlements(roles, permissions);
    }

    public boolean hasRequiredAdministratorEntitlements(UUID administratorId) {
        return Boolean.TRUE.equals(dsl.fetchOne(
                        "SELECT EXISTS (SELECT 1 FROM administrators a "
                                + "JOIN administrator_roles ar ON ar.administrator_id = a.id "
                                + "JOIN roles r ON r.id = ar.role_id "
                                + "WHERE a.id = ? AND a.enabled AND r.code = 'SUPER_ADMIN' "
                                + "AND NOT EXISTS (SELECT required.code FROM (VALUES "
                                + "('administrator:read'), ('administrator:write'), ('entitlement:read'), ('entitlement:write')"
                                + ") required(code) WHERE NOT EXISTS (SELECT 1 FROM role_permissions rp "
                                + "JOIN permissions p ON p.id = rp.permission_id "
                                + "WHERE rp.role_id = r.id AND p.code = required.code AND p.audience = 'identity-api'))) ",
                        administratorId)
                .get(0, Boolean.class));
    }

    @Transactional
    public void insert(UUID id, String username, String displayName, String passwordHash) {
        administrators.saveAndFlush(AdministratorEntity.create(id, username, displayName, passwordHash));
    }

    public boolean isEnabled(UUID id) {
        return find(id).map(Administrator::enabled).orElse(false);
    }

    public boolean actorHasPermission(UUID actorId, String permission) {
        return Boolean.TRUE.equals(dsl.fetchOne(
                        "SELECT EXISTS (SELECT 1 FROM administrators a "
                                + "JOIN administrator_roles ar ON ar.administrator_id = a.id "
                                + "JOIN roles r ON r.id = ar.role_id "
                                + "JOIN role_permissions rp ON rp.role_id = r.id "
                                + "JOIN permissions p ON p.id = rp.permission_id "
                                + "WHERE a.id = ? AND a.enabled AND r.code = 'SUPER_ADMIN' "
                                + "AND p.code = ? AND p.audience = 'identity-api')",
                        actorId,
                        permission)
                .get(0, Boolean.class));
    }

    @Transactional
    public void setEnabled(UUID id, boolean enabled) {
        administrators.findById(id).ifPresent(entity -> {
            entity.enabled = enabled;
            administrators.flush();
        });
    }

    public Set<String> roleCodes() {
        return Set.copyOf(dsl.fetch("SELECT code FROM roles ORDER BY code").getValues(0, String.class));
    }

    @Transactional
    public void replaceRoles(UUID administratorId, Set<String> roleCodes) {
        dsl.execute("DELETE FROM administrator_roles WHERE administrator_id = ?", administratorId);
        roleCodes.stream()
                .sorted()
                .forEach(code -> dsl.execute(
                        "INSERT INTO administrator_roles(administrator_id, role_id) SELECT ?, id FROM roles WHERE code = ?",
                        administratorId,
                        code));
    }

    public boolean hasPrivilegedAdministrator() {
        return Boolean.TRUE.equals(dsl.fetchOne("SELECT EXISTS (SELECT 1 FROM administrators a "
                        + "JOIN administrator_roles ar ON ar.administrator_id = a.id "
                        + "JOIN roles r ON r.id = ar.role_id "
                        + "WHERE a.enabled AND r.code = 'SUPER_ADMIN' "
                        + "AND NOT EXISTS (SELECT required.code FROM (VALUES "
                        + "('administrator:read'), ('administrator:write'), ('entitlement:read'), ('entitlement:write')"
                        + ") required(code) WHERE NOT EXISTS (SELECT 1 FROM role_permissions rp "
                        + "JOIN permissions p ON p.id = rp.permission_id "
                        + "WHERE rp.role_id = r.id AND p.code = required.code AND p.audience = 'identity-api'))) ")
                .get(0, Boolean.class));
    }

    public void audit(UUID actorId, UUID targetId, String action) {
        dsl.execute(
                "INSERT INTO administrator_audit(id, actor_administrator_id, target_administrator_id, action, outcome) "
                        + "VALUES (?, ?, ?, ?, 'SUCCESS')",
                UUID.randomUUID(),
                actorId,
                targetId,
                action);
    }

    public String passwordHash(UUID id) {
        return String.class.cast(dsl.fetchValue("SELECT password_hash FROM administrators WHERE id = ?", id));
    }

    public void lockByUsername(String username) {
        dsl.fetch("SELECT id FROM administrators WHERE username = ? FOR UPDATE", username);
    }

    public boolean lockEnabled(UUID id) {
        return Boolean.TRUE.equals(dsl.fetchValue("SELECT enabled FROM administrators WHERE id = ? FOR UPDATE", id));
    }

    public void auditRefreshReuse(UUID administratorId) {
        dsl.execute(
                "INSERT INTO administrator_audit(id, actor_administrator_id, target_administrator_id, action, outcome) "
                        + "VALUES (?, ?, ?, 'REFRESH_TOKEN_REUSE_DETECTED', 'DETECTED')",
                UUID.randomUUID(),
                administratorId,
                administratorId);
    }

    @Override
    public void auditClientScopeChange(String clientId) {
        auditClientChange(clientId, "MEDIA_SCOPE_ADDED_TO_CLIENT");
    }

    @Override
    public void auditIdentityAdminScopeChange(String clientId) {
        auditClientChange(clientId, "IDENTITY_ADMIN_SCOPE_ADDED_TO_CLIENT");
    }

    @Override
    public void auditClientPostLogoutUriChange(String clientId) {
        auditClientChange(clientId, "BFF_POST_LOGOUT_URI_ADDED");
    }

    private void auditClientChange(String clientId, String action) {
        dsl.execute(
                "INSERT INTO administrator_audit(id, target_client_id, action, outcome) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(),
                clientId,
                action,
                "APPLIED");
    }
}
