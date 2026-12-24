package com.ecommerce.api.product.dto;

import java.text.Normalizer;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

public record ProductListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(100) Integer size,
        @CodePointLength(max = 200) String q,

        @CodePointLength(max = 200) @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*+")
        String slug,

        UUID categoryId,
        UUID brandId,
        @Pattern(regexp = "name|createdAt|updatedAt") String sortBy,
        @Pattern(regexp = "asc|desc") String sortDirection) {
    public ProductListQuery {
        ProductCreateRequest.requireValidRawText(q);
        ProductCreateRequest.requireValidRawText(slug);
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = q == null ? null : Normalizer.normalize(q.trim(), Normalizer.Form.NFC);
        if (q != null && q.isEmpty()) q = null;
        slug = slug == null ? null : slug.trim();
        sortBy = sortBy == null ? "createdAt" : sortBy;
        sortDirection = sortDirection == null ? "desc" : sortDirection;
    }
}
