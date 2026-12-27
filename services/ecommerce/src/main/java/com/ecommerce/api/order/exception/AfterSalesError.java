package com.ecommerce.api.order.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum AfterSalesError implements BusinessError {
    AFTER_SALES_NOT_FOUND(ErrorCategory.NOT_FOUND),
    AFTER_SALES_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    AFTER_SALES_ORDER_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    AFTER_SALES_COMMAND_CONFLICT(ErrorCategory.CONFLICT),
    AFTER_SALES_CASE_EXISTS(ErrorCategory.CONFLICT),
    AFTER_SALES_TRANSITION_INVALID(ErrorCategory.CONFLICT),
    AFTER_SALES_COLLECTION_CONFLICT(ErrorCategory.CONFLICT);
    private final ErrorCategory category;

    AfterSalesError(ErrorCategory category) {
        this.category = category;
    }

    public String code() {
        return name();
    }

    public ErrorCategory category() {
        return category;
    }
}
