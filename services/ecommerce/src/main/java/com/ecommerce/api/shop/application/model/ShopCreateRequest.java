package com.ecommerce.api.shop.application.model;

import java.text.Normalizer;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.SlugSupport;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import tools.jackson.databind.JsonNode;

public record ShopCreateRequest(
        @NotNull UUID ownerId,

        @NotBlank @CodePointLength(max = ShopLimits.NAME_LENGTH)
        String name,

        @NotBlank @Size(max = ShopLimits.SLUG_LENGTH) @Pattern(regexp = SlugSupport.PATTERN)
        String slug,

        @CodePointLength(max = ShopLimits.DESCRIPTION_LENGTH)
        String description,

        @Pattern(regexp = "VND") String currency) {
    public ShopCreateRequest {
        name = name == null ? null : Normalizer.normalize(name.strip(), Normalizer.Form.NFC);
        description = description == null || description.strip().isEmpty() ? null : description.strip();
    }

    @JsonAnySetter
    public void rejectUnknown(String name, JsonNode ignored) {
        throw new IllegalArgumentException("Unsupported Shop field.");
    }
}
