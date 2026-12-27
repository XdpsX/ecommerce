package com.ecommerce.api.inventory.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum InventoryError implements BusinessError {
    INVENTORY_SKU_NOT_FOUND(ErrorCategory.NOT_FOUND),
    INVENTORY_ADJUSTMENT_NOT_FOUND(ErrorCategory.NOT_FOUND),
    INVENTORY_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    INVENTORY_INSUFFICIENT_STOCK(ErrorCategory.CONFLICT),
    INVENTORY_RESERVED_STOCK_CONFLICT(ErrorCategory.CONFLICT),
    ORDER_OPENING_STOCK_UNVERIFIED(ErrorCategory.CONFLICT),
    ORDER_INSUFFICIENT_STOCK(ErrorCategory.CONFLICT),
    AFTER_SALES_STOCK_LIMIT(ErrorCategory.CONFLICT),
    INVENTORY_QUANTITY_LIMIT(ErrorCategory.CONFLICT),
    INVENTORY_COMMAND_CONFLICT(ErrorCategory.CONFLICT);

    private final ErrorCategory category;

    InventoryError(ErrorCategory category) {
        this.category = category;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public ErrorCategory category() {
        return category;
    }
}
