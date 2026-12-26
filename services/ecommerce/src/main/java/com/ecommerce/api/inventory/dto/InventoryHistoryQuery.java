package com.ecommerce.api.inventory.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record InventoryHistoryQuery(
        @Min(0) Integer page, @Min(1) @Max(100) Integer size) {
    public InventoryHistoryQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
    }
}
