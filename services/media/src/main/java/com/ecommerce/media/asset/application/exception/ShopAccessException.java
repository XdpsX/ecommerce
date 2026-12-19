package com.ecommerce.media.asset.application.exception;

public final class ShopAccessException extends RuntimeException {
    private final Kind kind;

    public ShopAccessException(Kind kind) {
        super(kind.name());
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public enum Kind {
        UNAUTHENTICATED,
        FORBIDDEN,
        NOT_FOUND,
        UNAVAILABLE
    }
}
