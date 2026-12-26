package com.ecommerce.api.product.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SkuImageRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @JsonProperty(required = true) UUID galleryEntryId) {}
