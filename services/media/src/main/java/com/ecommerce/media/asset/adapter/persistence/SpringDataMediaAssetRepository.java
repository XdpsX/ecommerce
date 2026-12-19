package com.ecommerce.media.asset.adapter.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataMediaAssetRepository extends JpaRepository<MediaAssetEntity, UUID> {}
