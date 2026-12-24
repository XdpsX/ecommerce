package com.ecommerce.api.product.dto;

import java.util.UUID;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.SlugSupport;

public record ProductUpdateRequest(
        @NotBlank @CodePointLength(max = 200) String name,

        @NotBlank @CodePointLength(max = 200) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = 4000) String description,
        @NotNull UUID categoryId,
        UUID brandId,
        @NotNull @Min(0) Long expectedVersion) {
    public ProductUpdateRequest {
        ProductCreateRequest.requireValidRawText(name);
        ProductCreateRequest.requireValidRawText(slug);
        ProductCreateRequest.requireValidRawText(description);
        name = ProductCreateRequest.normalizeRequired(name);
        slug = ProductCreateRequest.trim(slug);
        description = ProductCreateRequest.normalizeOptional(description);
    }
}
