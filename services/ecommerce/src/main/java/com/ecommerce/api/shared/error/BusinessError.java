package com.ecommerce.api.shared.error;

public interface BusinessError {
    String code();

    ErrorCategory category();

    default String defaultMessage() {
        return code();
    }
}
