package com.ecommerce.api.variantoption.application.model;

import java.text.Normalizer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.text.TextNormalization;

public record VariantOptionListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(100) Integer size,
        @CodePointLength(max = 200) String q,
        Status status,
        @Pattern(regexp = "code|name|createdAt|updatedAt") String sortBy,
        @Pattern(regexp = "asc|desc") String sortDirection) {
    public VariantOptionListQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimBlankToNull(q);
        if (q != null) q = Normalizer.normalize(q, Normalizer.Form.NFC);
        sortBy = sortBy == null || sortBy.isEmpty() ? "name" : sortBy;
        sortDirection = sortDirection == null || sortDirection.isEmpty() ? "asc" : sortDirection;
    }
}
