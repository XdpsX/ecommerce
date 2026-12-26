package com.ecommerce.api.inventory.dto;

import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;

public record InventoryListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(100) Integer size,
        @CodePointLength(max = 200) String q,
        UUID productId,
        Status skuStatus,
        StockState stockState,
        @Pattern(regexp = "skuCode|onHand|updatedAt") String sortBy,
        @Pattern(regexp = "asc|desc") String sortDirection) {
    public InventoryListQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = InventoryAdjustmentRequest.normalize(q);
        sortBy = sortBy == null ? "skuCode" : sortBy;
        sortDirection = sortDirection == null ? "asc" : sortDirection;
    }
}
