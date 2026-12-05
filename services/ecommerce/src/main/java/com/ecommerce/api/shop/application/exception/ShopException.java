package com.ecommerce.api.shop.application.exception;

public final class ShopException extends RuntimeException {
    public enum Code {
        BAD_REQUEST,
        SHOP_NOT_FOUND,
        SHOP_SLUG_CONFLICT,
        SHOP_VERSION_CONFLICT,
        SHOP_STATE_CONFLICT,
        SHOP_OWNER_NOT_ELIGIBLE,
        SHOP_OWNER_VERIFICATION_UNAVAILABLE
    }

    private final Code code;

    public ShopException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
