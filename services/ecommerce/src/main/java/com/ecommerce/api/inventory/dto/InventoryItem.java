package com.ecommerce.api.inventory.dto;

import java.time.Instant;
import java.util.UUID;

import com.ecommerce.api.shared.model.Status;

public record InventoryItem(
        UUID skuId,
        UUID productId,
        String skuCode,
        String productName,
        Status skuStatus,
        int onHand,
        int reserved,
        int available,
        long version,
        Instant updatedAt,
        UUID updatedBy) {}
