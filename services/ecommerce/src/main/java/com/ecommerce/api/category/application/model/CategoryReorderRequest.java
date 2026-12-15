package com.ecommerce.api.category.application.model;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record CategoryReorderRequest(
        UUID parentId,
        @NotNull List<@NotNull UUID> orderedIds,
        @NotNull @PositiveOrZero Long expectedStructureRevision) {}
