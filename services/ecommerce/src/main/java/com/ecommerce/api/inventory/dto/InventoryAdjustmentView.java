package com.ecommerce.api.inventory.dto;

import java.time.Instant;
import java.util.UUID;

public record InventoryAdjustmentView(
        UUID id,
        UUID skuId,
        int delta,
        InventoryReason reason,
        String note,
        int quantityBefore,
        int quantityAfter,
        long versionAfter,
        Instant createdAt,
        UUID createdBy) {}
