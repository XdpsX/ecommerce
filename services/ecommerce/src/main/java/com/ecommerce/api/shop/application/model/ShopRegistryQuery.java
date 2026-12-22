package com.ecommerce.api.shop.application.model;

import java.text.Normalizer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Visibility;

public record ShopRegistryQuery(
        @Min(0) Integer page,
        @Min(1) @Max(ShopLimits.PAGE_SIZE) Integer size,
        @CodePointLength(max = ShopLimits.SEARCH_LENGTH) String q,
        @Pattern(regexp = "PENDING|ACTIVE") String status,
        Visibility visibility,
        @Pattern(regexp = "name|createdAt|updatedAt") String sortBy,
        @Pattern(regexp = "asc|desc") String sortDirection) {
    public ShopRegistryQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = q == null || q.strip().isEmpty() ? null : Normalizer.normalize(q.strip(), Normalizer.Form.NFC);
        sortBy = sortBy == null || sortBy.isEmpty() ? "createdAt" : sortBy;
        sortDirection = sortDirection == null || sortDirection.isEmpty() ? "desc" : sortDirection;
    }
}
