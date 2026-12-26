package com.ecommerce.api.product.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ecommerce.api.shared.model.Status;

public record SkuView(
        UUID id,
        UUID shopId,
        UUID productId,
        String code,
        String combinationKey,
        List<Selection> selections,
        String barcode,
        Status status,
        String basePrice,
        String salePrice,
        Instant saleStartsAt,
        Instant saleEndsAt,
        String effectivePrice,
        String saleState,
        boolean compatible,
        long version,
        String currency,
        Instant asOf,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        UUID imageGalleryEntryId,
        com.ecommerce.api.shared.model.PublicMediaImage image) {
    public SkuView {
        selections = List.copyOf(selections);
    }

    public record Selection(
            UUID optionId,
            String optionCode,
            String optionName,
            UUID valueId,
            String valueCode,
            String valueName,
            boolean active) {}
}
