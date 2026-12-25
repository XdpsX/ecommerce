package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.UniqueElements;

public record ProductOptionsRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @Size(max = 10) @UniqueElements List<@NotNull UUID> optionIds) {}
