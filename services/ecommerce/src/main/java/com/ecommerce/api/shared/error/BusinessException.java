package com.ecommerce.api.shared.error;

public final class BusinessException extends RuntimeException {
    private final BusinessError error;

    public BusinessException(BusinessError error) {
        this(error, error.defaultMessage());
    }

    public BusinessException(BusinessError error, String detail) {
        super(detail);
        this.error = java.util.Objects.requireNonNull(error);
    }

    public BusinessError error() {
        return error;
    }

    public String code() {
        return error.code();
    }
}
