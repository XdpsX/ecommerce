package com.ecommerce.api.product.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum SkuError implements BusinessError {
    SKU_NOT_FOUND(ErrorCategory.NOT_FOUND),
    SKU_CODE_CONFLICT(ErrorCategory.CONFLICT),
    SKU_COMBINATION_EXISTS(ErrorCategory.CONFLICT),
    SKU_SELECTION_NOT_ELIGIBLE(ErrorCategory.CONFLICT),
    SKU_CONFIGURATION_CONFLICT(ErrorCategory.CONFLICT),
    SKU_PRICE_REQUIRED(ErrorCategory.CONFLICT),
    SKU_WRITE_UNAVAILABLE(ErrorCategory.UNAVAILABLE);

    private final ErrorCategory category;

    SkuError(ErrorCategory category) {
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
