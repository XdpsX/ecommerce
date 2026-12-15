package com.ecommerce.api.category.application.model;

import jakarta.validation.constraints.NotBlank;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.TextNormalization;

public record CategoryNameQuery(
        @NotBlank @CodePointLength(max = CategoryLimits.NAME_LENGTH)
        String name) {
    public CategoryNameQuery {
        name = TextNormalization.trimAndNormalizeNfc(name);
    }
}
