package com.ecommerce.api.product.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum ProductError implements BusinessError {
    PRODUCT_NOT_FOUND(ErrorCategory.NOT_FOUND),
    PRODUCT_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    PRODUCT_SLUG_CONFLICT(ErrorCategory.CONFLICT),
    PRODUCT_SLUG_SUGGESTION_UNAVAILABLE(ErrorCategory.CONFLICT),
    PRODUCT_PUBLICATION_TRANSITION_INVALID(ErrorCategory.CONFLICT),
    PRODUCT_PUBLICATION_BLOCKED(ErrorCategory.CONFLICT),
    PRODUCT_LAST_ACTIVE_SKU(ErrorCategory.CONFLICT);

    private final ErrorCategory category;

    ProductError(ErrorCategory category) {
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
