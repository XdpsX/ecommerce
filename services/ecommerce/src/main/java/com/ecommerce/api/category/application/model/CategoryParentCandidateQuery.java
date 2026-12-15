package com.ecommerce.api.category.application.model;

import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.TextNormalization;

public record CategoryParentCandidateQuery(
        UUID excludeCategoryId,
        @CodePointLength(max = CategoryLimits.SEARCH_LENGTH) String q,
        @Min(0) Integer page,
        @Min(1) @Max(CategoryLimits.PAGE_SIZE) Integer size) {
    public CategoryParentCandidateQuery {
        q = TextNormalization.trimToNull(q);
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
    }
}
