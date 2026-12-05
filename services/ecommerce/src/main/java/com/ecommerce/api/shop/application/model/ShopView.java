package com.ecommerce.api.shop.application.model;

import java.time.Instant;
import java.util.UUID;

public record ShopView(
        UUID id,
        UUID ownerId,
        String name,
        String slug,
        String description,
        String currency,
        String status,
        String visibility,
        long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy) {}
