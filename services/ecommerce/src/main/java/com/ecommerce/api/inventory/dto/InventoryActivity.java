package com.ecommerce.api.inventory.dto;

import java.time.Instant;
import java.util.UUID;

public record InventoryActivity(
        String source,
        UUID commandId,
        UUID orderId,
        String operation,
        String note,
        int quantityBefore,
        int quantityAfter,
        Integer reservedBefore,
        Integer reservedAfter,
        long versionAfter,
        Instant createdAt,
        UUID createdBy,
        UUID caseId) {}
