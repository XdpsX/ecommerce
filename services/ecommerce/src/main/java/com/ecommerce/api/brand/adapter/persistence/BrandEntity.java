package com.ecommerce.api.brand.adapter.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "brands")
public class BrandEntity {
    @Id
    UUID id;

    @Column(nullable = false, length = 100)
    String name;

    @Column(nullable = false, length = 100)
    String slug;

    @Column(length = 4000)
    String description;

    @Column(name = "logo_asset_id")
    UUID logoAssetId;

    @Column(nullable = false, length = 16)
    String status;

    @Column(nullable = false, length = 16)
    String visibility;

    @Version
    @Column(nullable = false)
    Long version;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "created_by", nullable = false)
    UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    UUID updatedBy;

    protected BrandEntity() {}

    static BrandEntity create(BrandDataValues value) {
        BrandEntity entity = new BrandEntity();
        entity.id = value.id();
        entity.name = value.name();
        entity.slug = value.slug();
        entity.description = value.description();
        entity.logoAssetId = value.logoAssetId();
        entity.status = value.status();
        entity.visibility = value.visibility();
        entity.createdAt = value.now();
        entity.createdBy = value.actor();
        entity.updatedAt = value.now();
        entity.updatedBy = value.actor();
        return entity;
    }

    boolean update(BrandDataValues value) {
        boolean changed = !name.equals(value.name())
                || !slug.equals(value.slug())
                || !java.util.Objects.equals(description, value.description())
                || !java.util.Objects.equals(logoAssetId, value.logoAssetId())
                || !status.equals(value.status())
                || !visibility.equals(value.visibility());
        if (!changed) return false;
        name = value.name();
        slug = value.slug();
        description = value.description();
        logoAssetId = value.logoAssetId();
        status = value.status();
        visibility = value.visibility();
        updatedAt = value.now();
        updatedBy = value.actor();
        return true;
    }

    record BrandDataValues(
            UUID id,
            String name,
            String slug,
            String description,
            UUID logoAssetId,
            String status,
            String visibility,
            Instant now,
            UUID actor) {}
}
