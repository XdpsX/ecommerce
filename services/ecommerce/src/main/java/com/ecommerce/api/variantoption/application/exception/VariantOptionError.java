package com.ecommerce.api.variantoption.application.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum VariantOptionError implements BusinessError {
    VARIANT_OPTION_NOT_FOUND(ErrorCategory.NOT_FOUND),
    VARIANT_VALUE_NOT_FOUND(ErrorCategory.NOT_FOUND),
    VARIANT_OPTION_CODE_CONFLICT(ErrorCategory.CONFLICT),
    VARIANT_OPTION_NAME_CONFLICT(ErrorCategory.CONFLICT),
    VARIANT_VALUE_CODE_CONFLICT(ErrorCategory.CONFLICT),
    VARIANT_VALUE_NAME_CONFLICT(ErrorCategory.CONFLICT),
    VARIANT_OPTION_VERSION_CONFLICT(ErrorCategory.CONFLICT);

    private final ErrorCategory category;

    VariantOptionError(ErrorCategory category) {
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
