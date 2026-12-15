package com.ecommerce.api.variantoption.application.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import com.fasterxml.jackson.annotation.JsonSetter;

public class VariantOptionValueCreateRequest extends VariantOptionCodeRequest {
    @NotNull
    @PositiveOrZero
    private Long expectedVersion;

    @JsonSetter("expectedVersion")
    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public Long expectedVersion() {
        return expectedVersion;
    }
}
