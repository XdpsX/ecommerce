package com.ecommerce.api.variantoption.application.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.TextNormalization;

public record VariantOptionLookupQuery(
        @Min(0) Integer page,
        @Min(1) @Max(100) Integer size,
        @CodePointLength(max = 100) String q) {
    public VariantOptionLookupQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimToNull(q);
    }
}
