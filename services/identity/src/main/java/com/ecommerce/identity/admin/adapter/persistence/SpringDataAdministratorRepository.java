package com.ecommerce.identity.admin.adapter.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataAdministratorRepository extends JpaRepository<AdministratorEntity, UUID> {
    Optional<AdministratorEntity> findByUsername(String username);
}
