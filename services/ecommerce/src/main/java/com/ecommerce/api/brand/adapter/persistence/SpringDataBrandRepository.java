package com.ecommerce.api.brand.adapter.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SpringDataBrandRepository extends JpaRepository<BrandEntity, UUID> {}
