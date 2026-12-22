package com.ecommerce.api.brand.application.model;

import java.time.Instant;
import java.util.UUID;

import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.PublicMediaImage;

public record BrandData(
        UUID id,
        String name,
        String slug,
        String description,
        UUID logoAssetId,
        String status,
        String visibility,
        Long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        String logoUrl,
        String logoThumbnailUrl,
        String logoPreviewUrl) {

    public BrandData(
            UUID id,
            String name,
            String slug,
            String description,
            UUID logoAssetId,
            String status,
            String visibility,
            Long version,
            Instant createdAt,
            UUID createdBy,
            Instant updatedAt,
            UUID updatedBy) {
        this(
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
                null,
                null,
                null);
    }

    public void requireVersion(long expected) {
        if (expected < 0 || !java.util.Objects.equals(version, expected)) {
            throw new BusinessException(BrandError.BRAND_VERSION_CONFLICT);
        }
    }

    public static BrandData create(
            UUID id,
            String name,
            String slug,
            String description,
            UUID logoAssetId,
            String status,
            String visibility,
            Instant now,
            UUID actor) {
        return new BrandData(
                id, name, slug, description, logoAssetId, status, visibility, null, now, actor, now, actor);
    }

    public BrandData withLogo(PublicMediaImage image) {
        return new BrandData(
                id,
                name,
                slug,
                description,
                image == null ? null : image.id(),
                status,
                visibility,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy,
                image == null ? null : image.url(),
                image == null ? null : image.thumbnailUrl(),
                image == null ? null : image.previewUrl());
    }
}
