package com.ecommerce.api.product.dto;

import java.util.Locale;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.text.TextNormalization;

public record SkuListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(100) Integer size,
        @CodePointLength(max = 128) String q,
        Status status,
        @Pattern(regexp = "^[A-Z0-9][A-Z0-9_-]{0,63}$") String exactCode) {
    public SkuListQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = TextNormalization.trimToNull(q);
        exactCode = exactCode == null ? null : exactCode.trim().toUpperCase(Locale.ROOT);
    }
}
