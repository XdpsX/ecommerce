package com.ecommerce.api.product.dto;

import java.time.Instant;
import java.util.List;

public record SkuPage(
        List<SkuView> content, long totalElements, int totalPages, int number, int size, long version, Instant asOf) {
    public SkuPage {
        content = List.copyOf(content);
    }
}
