package com.ecommerce.api.category.application.model;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

public record CategoryStructureBatchRequest(
        @NotNull @PositiveOrZero Long expectedStructureRevision,

        @NotBlank @Pattern(regexp = "ALL|EFFECTIVELY_VISIBLE")
        String projection,

        @NotNull List<@NotNull @Valid CategoryVersion> expectedVersions,
        @NotNull List<@NotNull @Valid CategoryStructureMove> moves,
        @NotNull List<@NotNull @Valid CategoryStructureOrder> orders) {
    public record CategoryVersion(
            @NotNull UUID categoryId,
            @NotNull @PositiveOrZero Long version) {}

    public record CategoryStructureMove(@NotNull UUID categoryId, UUID parentId, UUID beforeId, UUID afterId) {}

    public record CategoryStructureOrder(
            UUID parentId, @NotNull List<@NotNull UUID> orderedIds) {}
}
