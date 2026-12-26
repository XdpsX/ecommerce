package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ProductGalleryRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @Size(max = 10) List<@NotNull @Valid Entry> entries,
        @NotNull @Size(max = 10) List<@NotNull UUID> clearSkuImageEntryIds) {
    public record Entry(
            @JsonProperty(required = true) UUID id, @NotNull UUID mediaId) {}
}
