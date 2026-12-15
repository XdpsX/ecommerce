package com.ecommerce.api.category.application.model;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shared.text.SlugSupport;
import com.ecommerce.api.shared.text.TextNormalization;

public record CategoryCreateRequest(
        @NotBlank @CodePointLength(max = CategoryLimits.NAME_LENGTH)
        String name,

        @Size(max = CategoryLimits.SLUG_LENGTH) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = CategoryLimits.DESCRIPTION_LENGTH)
        String description,

        UUID imageAssetId,
        UUID parentId,
        Status status,
        Visibility visibility) {
    public CategoryCreateRequest {
        name = TextNormalization.trimAndNormalizeNfc(name);
        slug = TextNormalization.trimBlankToNull(slug);
        description = description == null || description.isBlank() ? null : description.trim();
        status = status == null ? Status.INACTIVE : status;
        visibility = visibility == null ? Visibility.PRIVATE : visibility;
    }
}
