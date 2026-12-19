package com.ecommerce.media.asset.domain;

import java.util.UUID;

/** Immutable ownership boundary for a Media record. */
public record MediaScope(Type type, UUID shopId) {
    public MediaScope {
        if (type == null || (type == Type.PLATFORM) != (shopId == null)) {
            throw new IllegalArgumentException("Media scope shape is invalid.");
        }
    }

    public static MediaScope platform() {
        return new MediaScope(Type.PLATFORM, null);
    }

    public static MediaScope shop(UUID shopId) {
        return new MediaScope(Type.SHOP, shopId);
    }

    public enum Type {
        PLATFORM,
        SHOP
    }
}
