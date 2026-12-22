package com.ecommerce.api.brand.application.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.brand.domain.model.BrandLimits;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shared.text.TextNormalization;

public record BrandListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(BrandLimits.PAGE_SIZE) Integer size,
        @CodePointLength(max = BrandLimits.SEARCH_LENGTH) String q,
        Status status,
        Visibility visibility,
        @Pattern(regexp = "name|createdAt|updatedAt") String sortBy,
        @Pattern(regexp = "asc|desc") String sortDirection) {
    public BrandListQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimToNull(q);
        sortBy = sortBy == null || sortBy.isEmpty() ? "createdAt" : sortBy;
        sortDirection = sortDirection == null || sortDirection.isEmpty() ? "desc" : sortDirection;
    }
}
