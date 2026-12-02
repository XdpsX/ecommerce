package com.ecommerce.api.variantoption.application.model;

import java.time.Instant;
import java.util.UUID;

public record VariantOptionSummary(
        UUID id,
        String code,
        String name,
        String status,
        long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy) {}
