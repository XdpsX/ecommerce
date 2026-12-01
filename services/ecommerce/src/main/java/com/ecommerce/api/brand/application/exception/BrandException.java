package com.ecommerce.api.brand.application.exception;

public class BrandException extends RuntimeException {
    private final Kind kind;

    public BrandException(Kind kind, String detail) {
        super(detail);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return kind.name();
    }

    public enum Kind {
        BAD_REQUEST,
        BRAND_NOT_FOUND,
        BRAND_NAME_CONFLICT,
        BRAND_SLUG_CONFLICT,
        BRAND_VERSION_CONFLICT,
        BRAND_SLUG_SUGGESTION_UNAVAILABLE
    }
}
