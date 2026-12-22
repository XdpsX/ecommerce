package com.ecommerce.api.brand.adapter.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.domain.model.BrandLimits;

@Entity
@Table(name = "brands")
public class BrandEntity {
    @Id
    UUID id;

    @Column(nullable = false, length = BrandLimits.NAME_LENGTH)
    String name;

    @Column(nullable = false, length = BrandLimits.SLUG_LENGTH)
    String slug;

    @Column(length = BrandLimits.DESCRIPTION_LENGTH)
    String description;

    @Column(name = "logo_asset_id")
    UUID logoAssetId;

    @Column(name = "logo_url")
    String logoUrl;

    @Column(name = "logo_thumbnail_url")
    String logoThumbnailUrl;

    @Column(name = "logo_preview_url")
    String logoPreviewUrl;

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

    static BrandEntity create(BrandData value) {
        BrandEntity entity = new BrandEntity();
        entity.id = value.id();
        entity.name = value.name();
        entity.slug = value.slug();
        entity.description = value.description();
        entity.logoAssetId = value.logoAssetId();
        entity.logoUrl = value.logoUrl();
        entity.logoThumbnailUrl = value.logoThumbnailUrl();
        entity.logoPreviewUrl = value.logoPreviewUrl();
        entity.status = value.status();
        entity.visibility = value.visibility();
        entity.createdAt = value.updatedAt();
        entity.createdBy = value.updatedBy();
        entity.updatedAt = value.updatedAt();
        entity.updatedBy = value.updatedBy();
        return entity;
    }

    boolean update(BrandData value) {
        boolean changed = !name.equals(value.name())
                || !slug.equals(value.slug())
                || !java.util.Objects.equals(description, value.description())
                || !java.util.Objects.equals(logoAssetId, value.logoAssetId())
                || !java.util.Objects.equals(logoUrl, value.logoUrl())
                || !java.util.Objects.equals(logoThumbnailUrl, value.logoThumbnailUrl())
                || !java.util.Objects.equals(logoPreviewUrl, value.logoPreviewUrl())
                || !status.equals(value.status())
                || !visibility.equals(value.visibility());
        if (!changed) return false;
        name = value.name();
        slug = value.slug();
        description = value.description();
        logoAssetId = value.logoAssetId();
        logoUrl = value.logoUrl();
        logoThumbnailUrl = value.logoThumbnailUrl();
        logoPreviewUrl = value.logoPreviewUrl();
        status = value.status();
        visibility = value.visibility();
        updatedAt = value.updatedAt();
        updatedBy = value.updatedBy();
        return true;
    }

    public BrandData toData() {
        return new BrandData(
                id,
                name,
                slug,
                description,
                logoAssetId,
                status,
                visibility,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy,
                logoUrl,
                logoThumbnailUrl,
                logoPreviewUrl);
    }
}
