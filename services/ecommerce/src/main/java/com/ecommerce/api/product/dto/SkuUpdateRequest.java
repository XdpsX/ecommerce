package com.ecommerce.api.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

import com.ecommerce.api.shared.model.Status;

public record SkuUpdateRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Pattern(regexp = "^[\\x20-\\x7E]{1,128}$") String barcode,
        @NotNull Status status) {
    public SkuUpdateRequest {
        barcode = barcode == null ? null : barcode.trim();
        barcode = barcode == null || barcode.isEmpty() ? null : barcode;
    }
}
