package com.ecommerce.api.category.application.model;

import java.util.Locale;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shared.text.TextNormalization;

public record CategoryListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(CategoryLimits.PAGE_SIZE) Integer size,
        @CodePointLength(max = CategoryLimits.SEARCH_LENGTH) String q,
        Status status,
        Visibility visibility,
        UUID parentId,
        Boolean rootsOnly,
        UUID rootId,
        @Pattern(regexp = "createdAt|updatedAt|name") String sortBy,
        @Pattern(regexp = "asc|desc") String sortDirection) {
    public CategoryListQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimToNull(q);
        if (q != null) q = q.toLowerCase(Locale.ROOT);
        rootsOnly = rootsOnly != null && rootsOnly;
        sortBy = sortBy == null || sortBy.isEmpty() ? "createdAt" : sortBy;
        sortDirection = sortDirection == null || sortDirection.isEmpty() ? "desc" : sortDirection;
    }
}
