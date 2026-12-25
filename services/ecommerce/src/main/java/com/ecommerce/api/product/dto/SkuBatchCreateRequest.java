package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record SkuBatchCreateRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Item> items) {
    public record Item(
            @NotNull @Pattern(regexp = "^[A-Z0-9][A-Z0-9_-]{0,63}$")
            String code,

            @Pattern(regexp = "^[\\x20-\\x7E]{1,128}$") String barcode,
            @NotNull @Size(max = 10) List<@NotNull @Valid Selection> selections) {
        public Item {
            code = code == null ? null : code.trim().toUpperCase(Locale.ROOT);
            barcode = barcode == null ? null : barcode.trim();
            barcode = barcode == null || barcode.isEmpty() ? null : barcode;
        }
    }

    public record Selection(@NotNull UUID optionId, @NotNull UUID valueId) {}
}
