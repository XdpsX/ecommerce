package com.ecommerce.api.brand.application.model;

import java.time.Instant;
import java.util.UUID;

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
        UUID updatedBy) {}
