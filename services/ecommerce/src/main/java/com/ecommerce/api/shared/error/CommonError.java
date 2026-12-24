package com.ecommerce.api.shared.error;

public enum CommonError implements BusinessError {
    BAD_REQUEST,
    VALIDATION_FAILED,
    WRITE_CONTENTION(ErrorCategory.UNAVAILABLE);

    private final ErrorCategory category;

    CommonError() {
        this(ErrorCategory.BAD_REQUEST);
    }

    CommonError(ErrorCategory category) {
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
