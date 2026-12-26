package com.ecommerce.api.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record ProductPublicationRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull ProductPublicationStatus publicationStatus) {}
