package com.ecommerce.api.product.dto;

import java.time.Instant;
import java.util.UUID;

public record ProductView(
        UUID id,
        UUID shopId,
        String name,
        String slug,
        String description,
        String publicationStatus,
        ProductCategoryReference category,
        ProductBrandReference brand,
        long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        ProductPriceRange priceRange) {}
