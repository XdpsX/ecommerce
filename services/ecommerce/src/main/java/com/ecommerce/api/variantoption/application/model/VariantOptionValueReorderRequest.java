package com.ecommerce.api.variantoption.application.model;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import com.fasterxml.jackson.annotation.JsonAnySetter;

public record VariantOptionValueReorderRequest(
        @NotNull List<@NotNull UUID> orderedIds,
        @NotNull @PositiveOrZero Long expectedVersion) {
    @JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported request field.");
    }
}
