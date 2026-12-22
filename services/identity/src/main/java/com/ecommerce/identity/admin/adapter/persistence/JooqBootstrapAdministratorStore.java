package com.ecommerce.identity.admin.adapter.persistence;

import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.identity.admin.application.exception.AdministratorException;
import com.ecommerce.identity.admin.application.port.BootstrapAdministratorStore;

@Repository
class JooqBootstrapAdministratorStore implements BootstrapAdministratorStore {
    private final DSLContext dsl;

    JooqBootstrapAdministratorStore(DSLContext dsl) {
        this.dsl = dsl;
    }

    public Marker lockMarker() {
        Integer singleton = dsl.fetchOne(
                        "SELECT singleton_id FROM identity_security_state WHERE singleton_id = 1 FOR UPDATE")
                .get(0, Integer.class);
        if (singleton == null) throw new AdministratorException("Identity security state is not initialized.");
        var row = dsl.fetchOne("SELECT bootstrap_completed_at IS NOT NULL AS completed, bootstrap_administrator_id "
                + "FROM identity_security_state WHERE singleton_id = 1");
        return new Marker(row.get("completed", Boolean.class), row.get("bootstrap_administrator_id", UUID.class));
    }

    public int administratorCount() {
        return dsl.fetchOne("SELECT COUNT(*) FROM administrators").get(0, Integer.class);
    }

    public void create(UUID administratorId, String username, String displayName, String passwordHash) {
        dsl.execute(
                "INSERT INTO administrators(id, username, display_name, password_hash, enabled) VALUES (?, ?, ?, ?, TRUE)",
                administratorId,
                username,
                displayName,
                passwordHash);
        dsl.execute(
                "INSERT INTO administrator_roles(administrator_id, role_id) "
                        + "SELECT ?, id FROM roles WHERE code = 'SUPER_ADMIN'",
                administratorId);
        if (dsl.fetchOne(
                                "SELECT COUNT(*) FROM administrator_roles ar JOIN roles r ON r.id = ar.role_id "
                                        + "WHERE ar.administrator_id = ? AND r.code = 'SUPER_ADMIN'",
                                administratorId)
                        .get(0, Integer.class)
                != 1) {
            throw new AdministratorException("SUPER_ADMIN role is not initialized.");
        }
        dsl.execute(
                "UPDATE identity_security_state SET bootstrap_completed_at = CURRENT_TIMESTAMP, "
                        + "bootstrap_administrator_id = ? WHERE singleton_id = 1 AND bootstrap_completed_at IS NULL",
                administratorId);
        dsl.execute(
                "INSERT INTO administrator_audit(id, target_administrator_id, action, outcome) "
                        + "VALUES (?, ?, 'BOOTSTRAP_ADMINISTRATOR_CREATED', 'SUCCESS')",
                UUID.randomUUID(),
                administratorId);
    }
}
