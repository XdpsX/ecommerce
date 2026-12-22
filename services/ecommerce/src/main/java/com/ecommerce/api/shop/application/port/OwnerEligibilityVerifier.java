package com.ecommerce.api.shop.application.port;

import java.util.UUID;

public interface OwnerEligibilityVerifier {
    void verify(UUID ownerId, String delegatedAccessToken);
}
