package com.ecommerce.api.cart;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum CartError implements BusinessError {
    CART_VERSION_CONFLICT,
    CART_SESSION_CHANGED,
    CART_IMPORT_REUSED,
    CART_MERGE_LIMIT,
    CART_IMPORT_NOT_FOUND;

    public String code() {
        return name();
    }

    public ErrorCategory category() {
        return this == CART_IMPORT_NOT_FOUND ? ErrorCategory.NOT_FOUND : ErrorCategory.CONFLICT;
    }
}
