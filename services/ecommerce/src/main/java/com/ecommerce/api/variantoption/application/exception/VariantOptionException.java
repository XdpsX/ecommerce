package com.ecommerce.api.variantoption.application.exception;

public class VariantOptionException extends RuntimeException {
    private final Code code;

    public VariantOptionException(Code code, String detail) {
        super(detail);
        this.code = code;
    }

    public Code code() {
        return code;
    }

    public enum Code {
        BAD_REQUEST,
        VALIDATION_FAILED,
        VARIANT_OPTION_NOT_FOUND,
        VARIANT_VALUE_NOT_FOUND,
        VARIANT_OPTION_CODE_CONFLICT,
        VARIANT_OPTION_NAME_CONFLICT,
        VARIANT_VALUE_CODE_CONFLICT,
        VARIANT_VALUE_NAME_CONFLICT,
        VARIANT_OPTION_VERSION_CONFLICT
    }
}
