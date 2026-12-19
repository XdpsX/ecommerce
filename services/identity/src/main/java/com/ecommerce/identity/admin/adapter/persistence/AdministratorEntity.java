package com.ecommerce.identity.admin.adapter.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.ecommerce.identity.admin.domain.Administrator;

@Entity
@Table(name = "administrators")
class AdministratorEntity {
    @Id
    UUID id;

    @Column(nullable = false, unique = true)
    String username;

    @Column(name = "display_name", nullable = false)
    String displayName;

    @Column(name = "password_hash", nullable = false)
    String passwordHash;

    @Column(nullable = false)
    boolean enabled;

    protected AdministratorEntity() {}

    Administrator toDomain() {
        return new Administrator(id, username, displayName, enabled);
    }

    static AdministratorEntity create(UUID id, String username, String displayName, String passwordHash) {
        AdministratorEntity entity = new AdministratorEntity();
        entity.id = id;
        entity.username = username;
        entity.displayName = displayName;
        entity.passwordHash = passwordHash;
        entity.enabled = true;
        return entity;
    }
}
