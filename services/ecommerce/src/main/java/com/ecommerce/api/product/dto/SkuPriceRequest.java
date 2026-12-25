package com.ecommerce.api.product.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

public record SkuPriceRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Pattern(regexp = "^(0|[1-9][0-9]{0,11})$") String basePrice,
        @Pattern(regexp = "^(0|[1-9][0-9]{0,11})$") String salePrice,
        Instant saleStartsAt,
        Instant saleEndsAt) {}
