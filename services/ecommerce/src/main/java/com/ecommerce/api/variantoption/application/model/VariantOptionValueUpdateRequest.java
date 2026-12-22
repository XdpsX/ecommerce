package com.ecommerce.api.variantoption.application.model;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.text.TextNormalization;
import com.ecommerce.api.variantoption.domain.VariantOptionCodePolicy;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;

public record VariantOptionValueUpdateRequest(
        @NotNull @CodePointLength(min = 1, max = VariantOptionCodePolicy.NAME_LENGTH)
        String name,

        @NotNull Status status,
        @NotNull @PositiveOrZero Long expectedVersion) {
    public VariantOptionValueUpdateRequest {
        name = TextNormalization.trimAndNormalizeNfc(name);
    }

    @AssertTrue
    @JsonIgnore
    public boolean isNameUnicodeWellFormed() {
        return VariantOptionCodePolicy.wellFormedUnicode(name);
    }

    @JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported request field.");
    }
}
