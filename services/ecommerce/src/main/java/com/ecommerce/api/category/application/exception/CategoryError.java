package com.ecommerce.api.category.application.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum CategoryError implements BusinessError {
    CATEGORY_NOT_FOUND(ErrorCategory.NOT_FOUND),
    CATEGORY_VERSION_CONFLICT(ErrorCategory.CONFLICT),
    CATEGORY_STRUCTURE_CONFLICT(ErrorCategory.CONFLICT),
    CATEGORY_SLUG_CONFLICT(ErrorCategory.CONFLICT),
    CATEGORY_IN_USE(ErrorCategory.CONFLICT),
    CATEGORY_NOT_ASSIGNABLE(ErrorCategory.CONFLICT),
    INVALID_CATEGORY_HIERARCHY(ErrorCategory.BAD_REQUEST),
    CATEGORY_DEPTH_EXCEEDED(ErrorCategory.BAD_REQUEST);

    private final ErrorCategory category;

    CategoryError(ErrorCategory category) {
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
