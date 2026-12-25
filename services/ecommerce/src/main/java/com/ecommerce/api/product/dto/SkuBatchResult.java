package com.ecommerce.api.product.dto;

import java.time.Instant;
import java.util.List;

public record SkuBatchResult(List<SkuView> content, long version, Instant asOf) {
    public SkuBatchResult {
        content = List.copyOf(content);
    }
}
