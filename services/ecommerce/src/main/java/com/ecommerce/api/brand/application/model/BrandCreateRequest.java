package com.ecommerce.api.brand.application.model;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.brand.domain.model.BrandLimits;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shared.text.SlugSupport;
import com.ecommerce.api.shared.text.TextNormalization;

public record BrandCreateRequest(
        @NotNull @CodePointLength(min = 1, max = BrandLimits.NAME_LENGTH)
        String name,

        @Size(max = BrandLimits.SLUG_LENGTH) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = BrandLimits.DESCRIPTION_LENGTH)
        String description,

        UUID logoAssetId,
        Status status,
        Visibility visibility) {
    public BrandCreateRequest {
        name = TextNormalization.trimAndNormalizeNfc(name);
        slug = TextNormalization.trimBlankToNull(slug);
        description = TextNormalization.trimToNull(description);
        status = status == null ? Status.INACTIVE : status;
        visibility = visibility == null ? Visibility.PRIVATE : visibility;
    }
}
