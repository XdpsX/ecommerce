package com.ecommerce.api.brand.application.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum BrandError implements BusinessError {
    BRAND_NOT_FOUND(ErrorCategory.NOT_FOUND, "The Brand does not exist."),
    BRAND_NAME_CONFLICT(ErrorCategory.CONFLICT, null),
    BRAND_SLUG_CONFLICT(ErrorCategory.CONFLICT, null),
    BRAND_VERSION_CONFLICT(ErrorCategory.CONFLICT, "The Brand has changed."),
    BRAND_NOT_ASSIGNABLE(ErrorCategory.CONFLICT, "The Brand is not currently assignable."),
    BRAND_IN_USE(ErrorCategory.CONFLICT, "The Brand is assigned to a Product."),
    BRAND_SLUG_SUGGESTION_UNAVAILABLE(ErrorCategory.CONFLICT, "No Brand slug suggestion is currently available.");

    private final ErrorCategory category;
    private final String message;

    BrandError(ErrorCategory category, String message) {
        this.category = category;
        this.message = message;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public ErrorCategory category() {
        return category;
    }

    @Override
    public String defaultMessage() {
        return message == null ? name() : message;
    }
}
