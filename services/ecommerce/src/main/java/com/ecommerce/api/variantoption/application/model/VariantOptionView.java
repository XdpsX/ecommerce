package com.ecommerce.api.variantoption.application.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record VariantOptionView(
        UUID id,
        String code,
        String name,
        String status,
        long version,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        List<Value> values) {
    public VariantOptionView {
        values = List.copyOf(values);
    }

    public record Value(
            UUID id,
            String code,
            String name,
            String status,
            int position,
            Instant createdAt,
            UUID createdBy,
            Instant updatedAt,
            UUID updatedBy) {}
}
