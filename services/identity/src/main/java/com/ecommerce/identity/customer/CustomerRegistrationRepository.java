package com.ecommerce.identity.customer;

import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.identity.admin.application.exception.DuplicateAdministratorException;

@Repository
class CustomerRegistrationRepository {
    private final DSLContext dsl;

    CustomerRegistrationRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    @Transactional
    public UUID insert(String username, String displayName, String passwordHash) {
        UUID id = UUID.randomUUID();
        if (dsl.execute(
                        "INSERT INTO administrators (id, username, display_name, password_hash) VALUES (?, ?, ?, ?) ON CONFLICT (username) DO NOTHING",
                        id,
                        username,
                        displayName,
                        passwordHash)
                != 1) {
            throw new DuplicateAdministratorException();
        }
        if (dsl.execute(
                        "INSERT INTO administrator_roles (administrator_id, role_id) SELECT ?, id FROM roles WHERE code = 'CUSTOMER'",
                        id)
                != 1) {
            throw new IllegalStateException("CUSTOMER role is not initialized.");
        }
        return id;
    }
}
