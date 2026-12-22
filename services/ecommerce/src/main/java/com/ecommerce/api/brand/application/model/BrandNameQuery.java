package com.ecommerce.api.brand.application.model;

import jakarta.validation.constraints.NotNull;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.brand.domain.model.BrandLimits;
import com.ecommerce.api.shared.text.TextNormalization;

public record BrandNameQuery(
        @NotNull @CodePointLength(min = 1, max = BrandLimits.NAME_LENGTH)
        String name) {
    public BrandNameQuery {
        name = TextNormalization.trimAndNormalizeNfc(name);
    }
}
