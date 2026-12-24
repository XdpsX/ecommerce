package com.ecommerce.api.product.dto;

import jakarta.validation.constraints.NotBlank;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.TextNormalization;

public record ProductNameQuery(
        @NotBlank @CodePointLength(max = 200) String name) {
    public ProductNameQuery {
        ProductCreateRequest.requireValidRawText(name);
        name = TextNormalization.trimAndNormalizeNfc(name);
    }
}
