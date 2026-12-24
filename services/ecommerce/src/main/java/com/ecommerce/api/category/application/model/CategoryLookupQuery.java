package com.ecommerce.api.category.application.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.TextNormalization;

public record CategoryLookupQuery(
        @Min(0) Integer page,
        @Min(1) @Max(CategoryLimits.PAGE_SIZE) Integer size,
        @CodePointLength(max = CategoryLimits.SEARCH_LENGTH) String q) {
    public CategoryLookupQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimToNull(q);
    }
}
