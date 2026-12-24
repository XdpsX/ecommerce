package com.ecommerce.api.brand.application.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.brand.domain.model.BrandLimits;
import com.ecommerce.api.shared.text.TextNormalization;

public record BrandLookupQuery(
        @Min(0) Integer page,
        @Min(1) @Max(BrandLimits.PAGE_SIZE) Integer size,
        @CodePointLength(max = BrandLimits.SEARCH_LENGTH) String q) {
    public BrandLookupQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimToNull(q);
    }
}
