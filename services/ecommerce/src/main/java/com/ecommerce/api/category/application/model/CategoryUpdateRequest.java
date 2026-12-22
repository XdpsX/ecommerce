package com.ecommerce.api.category.application.model;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shared.text.SlugSupport;
import com.ecommerce.api.shared.text.TextNormalization;

public record CategoryUpdateRequest(
        @NotBlank @CodePointLength(max = CategoryLimits.NAME_LENGTH)
        String name,

        @NotBlank @Size(max = CategoryLimits.SLUG_LENGTH) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = CategoryLimits.DESCRIPTION_LENGTH)
        String description,

        CategoryImageAction imageAction,
        UUID imageAssetId,
        @NotNull Status status,
        @NotNull Visibility visibility,
        @NotNull @PositiveOrZero Long expectedVersion) {
    public CategoryUpdateRequest {
        name = TextNormalization.trimAndNormalizeNfc(name);
        slug = TextNormalization.trim(slug);
        description = description == null || description.isBlank() ? null : description.trim();
        imageAction = imageAction == null ? CategoryImageAction.KEEP : imageAction;
    }
}
