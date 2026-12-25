package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.UUID;

public record ProductOptionsView(UUID productId, long version, List<Option> options) {
    public ProductOptionsView {
        options = List.copyOf(options);
    }

    public record Option(UUID id, String code, String name, String status, int position) {}
}
