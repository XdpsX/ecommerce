package com.ecommerce.api.shared.error;

public enum CommonError implements BusinessError {
    BAD_REQUEST,
    VALIDATION_FAILED;

    @Override
    public String code() {
        return name();
    }

    @Override
    public ErrorCategory category() {
        return ErrorCategory.BAD_REQUEST;
    }
}
