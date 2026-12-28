package com.ecommerce.api.order.exception;

import java.util.UUID;

public final class CheckoutAlreadyPlaced extends RuntimeException {
    private final UUID orderId;

    public CheckoutAlreadyPlaced(UUID orderId) {
        this.orderId = orderId;
    }

    public UUID orderId() {
        return orderId;
    }
}
