package com.ecommerce.api.product.dto;

import java.text.Normalizer;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.SlugSupport;

public record ProductCreateRequest(
        @NotBlank @CodePointLength(max = 200) String name,

        @NotBlank @CodePointLength(max = 200) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = 4000) String description,
        @NotNull UUID categoryId,
        UUID brandId) {
    public ProductCreateRequest {
        requireValidRawText(name);
        requireValidRawText(slug);
        requireValidRawText(description);
        name = normalizeRequired(name);
        slug = trim(slug);
        description = normalizeOptional(description);
    }

    static String normalizeRequired(String value) {
        return value == null ? null : Normalizer.normalize(value.trim(), Normalizer.Form.NFC);
    }

    static String normalizeOptional(String value) {
        String normalized = normalizeRequired(value);
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }

    static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static void requireValidRawText(String value) {
        if (value == null) return;
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (current == 0) throw new IllegalArgumentException("Invalid Product text.");
            if (Character.isHighSurrogate(current)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1)))
                    throw new IllegalArgumentException("Invalid Product text.");
                index++;
            } else if (Character.isLowSurrogate(current)) {
                throw new IllegalArgumentException("Invalid Product text.");
            }
        }
    }
}
