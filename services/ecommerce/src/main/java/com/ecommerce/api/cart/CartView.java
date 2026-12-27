package com.ecommerce.api.cart;

import java.util.List;
import java.util.UUID;

public record CartView(
        UUID shopId, String shopName, long version, List<Line> lines, String subtotal, boolean hasIssues) {
    public enum Status {
        AVAILABLE,
        INSUFFICIENT_STOCK,
        UNAVAILABLE
    }

    public record Line(
            UUID productId,
            UUID skuId,
            int quantity,
            String name,
            String variant,
            String image,
            String unitPrice,
            String observedUnitPrice,
            boolean priceChanged,
            Status status,
            String lineSubtotal) {}

    public record Summary(UUID shopId, String shopName, int lineCount) {}

    public record Index(List<Summary> items, boolean hasNext) {}

    public record ImportReceipt(UUID importId, UUID shopId, long resultingVersion) {}
}
