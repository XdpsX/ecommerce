package com.ecommerce.api.order.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum OrderError implements BusinessError {
    CHECKOUT_ALREADY_PLACED(ErrorCategory.CONFLICT),
    ORDER_NOT_FOUND(ErrorCategory.NOT_FOUND),
    ORDER_COMMAND_NOT_FOUND(ErrorCategory.NOT_FOUND),
    ORDER_SKU_NOT_FOUND(ErrorCategory.NOT_FOUND),
    ORDER_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    ORDER_COMMAND_CONFLICT(ErrorCategory.CONFLICT),
    ORDER_TRANSITION_INVALID(ErrorCategory.CONFLICT),
    ORDER_NOT_SELLABLE(ErrorCategory.CONFLICT),
    ORDER_PRICE_CHANGED(ErrorCategory.CONFLICT);

    private final ErrorCategory category;

    OrderError(ErrorCategory category) {
        this.category = category;
    }

    public String code() {
        return name();
    }

    public ErrorCategory category() {
        return category;
    }
}
