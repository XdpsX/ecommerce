package com.ecommerce.api.product.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record SaleSnapshot(
        UUID skuId,
        UUID productId,
        String productName,
        String skuCode,
        BigDecimal unitPrice,
        boolean sellable,
        List<Selection> selections) {
    public record Selection(
            UUID optionId, String optionCode, String optionName, UUID valueId, String valueCode, String valueName) {}
}
