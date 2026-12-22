package com.ecommerce.api.brand.application.model;

import java.time.Instant;
import java.util.UUID;

import com.ecommerce.api.shared.model.PublicMediaImage;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;

public record BrandView(
        UUID id,
        String name,
        String slug,
        String description,
        UUID logoAssetId,
        String status,
        String visibility,
        boolean effectivelyVisible,
        long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        PublicMediaImage logo) {
    public static BrandView from(BrandData data) {
        return new BrandView(
                data.id(),
                data.name(),
                data.slug(),
                data.description(),
                data.logoAssetId(),
                data.status(),
                data.visibility(),
                Status.ACTIVE.name().equals(data.status())
                        && Visibility.PUBLIC.name().equals(data.visibility()),
                data.version(),
                data.createdAt(),
                data.createdBy(),
                data.updatedAt(),
                data.updatedBy(),
                data.logoUrl() == null
                        ? null
                        : new PublicMediaImage(
                                data.logoAssetId(), data.logoUrl(), data.logoThumbnailUrl(), data.logoPreviewUrl()));
    }
}
