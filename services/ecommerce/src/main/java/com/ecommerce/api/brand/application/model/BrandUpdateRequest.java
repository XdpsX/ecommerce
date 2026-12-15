package com.ecommerce.api.brand.application.model;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.brand.domain.model.BrandLimits;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shared.text.SlugSupport;
import com.ecommerce.api.shared.text.TextNormalization;

public record BrandUpdateRequest(
        @NotNull @CodePointLength(min = 1, max = BrandLimits.NAME_LENGTH)
        String name,

        @NotNull @Size(max = BrandLimits.SLUG_LENGTH) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = BrandLimits.DESCRIPTION_LENGTH)
        String description,

        BrandLogoAction logoAction,
        UUID logoAssetId,
        @NotNull Status status,
        @NotNull Visibility visibility,
        @NotNull @PositiveOrZero Long expectedVersion) {
    public BrandUpdateRequest {
        name = TextNormalization.trimAndNormalizeNfc(name);
        slug = TextNormalization.trim(slug);
        description = TextNormalization.trimToNull(description);
        logoAction = logoAction == null ? BrandLogoAction.KEEP : logoAction;
    }
}
