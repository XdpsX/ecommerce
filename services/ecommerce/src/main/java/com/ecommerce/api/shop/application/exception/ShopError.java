package com.ecommerce.api.shop.application.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum ShopError implements BusinessError {
    SHOP_NOT_FOUND(ErrorCategory.NOT_FOUND),
    SHOP_SLUG_CONFLICT(ErrorCategory.CONFLICT),
    SHOP_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    SHOP_STATE_CONFLICT(ErrorCategory.CONFLICT),
    SHOP_OWNER_NOT_ELIGIBLE(ErrorCategory.CONFLICT),
    SHOP_OWNER_VERIFICATION_UNAVAILABLE(ErrorCategory.UNAVAILABLE);

    private final ErrorCategory category;

    ShopError(ErrorCategory category) {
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
