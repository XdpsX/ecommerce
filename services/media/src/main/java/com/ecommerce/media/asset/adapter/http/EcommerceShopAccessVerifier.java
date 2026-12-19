package com.ecommerce.media.asset.adapter.http;

import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
public class EcommerceShopAccessVerifier {
    private final BoundedEcommerceAccessClient client;

    public EcommerceShopAccessVerifier(BoundedEcommerceAccessClient client) {
        this.client = client;
    }

    public void verify(UUID shopId, String delegatedToken) {
        client.verify(shopId, delegatedToken);
    }
}
