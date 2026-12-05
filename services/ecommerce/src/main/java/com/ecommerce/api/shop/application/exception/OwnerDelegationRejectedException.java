package com.ecommerce.api.shop.application.exception;

public final class OwnerDelegationRejectedException extends RuntimeException {
    public enum Reason {
        UNAUTHENTICATED,
        FORBIDDEN
    }

    private final Reason reason;

    public OwnerDelegationRejectedException(Reason reason) {
        super("Identity rejected the delegated Owner verification request.");
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
