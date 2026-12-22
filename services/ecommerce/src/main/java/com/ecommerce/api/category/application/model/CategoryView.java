package com.ecommerce.api.category.application.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ecommerce.api.shared.model.PublicMediaImage;

public record CategoryView(
        UUID id,
        UUID parentId,
        String name,
        String slug,
        String description,
        UUID imageAssetId,
        String status,
        String visibility,
        int displayOrder,
        long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        long structureRevision,
        boolean effectivelyVisible,
        List<String> breadcrumb,
        PublicMediaImage image) {
    public static CategoryView from(
            CategoryData data, long structureRevision, boolean effectivelyVisible, List<String> breadcrumb) {
        return new CategoryView(
                data.id(),
                data.parentId(),
                data.name(),
                data.slug(),
                data.description(),
                data.imageAssetId(),
                data.status(),
                data.visibility(),
                data.displayOrder(),
                data.version() == null ? 0 : data.version(),
                data.createdAt(),
                data.createdBy(),
                data.updatedAt(),
                data.updatedBy(),
                structureRevision,
                effectivelyVisible,
                breadcrumb,
                data.imageUrl() == null
                        ? null
                        : new PublicMediaImage(
                                data.imageAssetId(),
                                data.imageUrl(),
                                data.imageThumbnailUrl(),
                                data.imagePreviewUrl()));
    }
}
