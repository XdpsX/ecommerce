package com.ecommerce.api.shop.application.port;

import java.util.UUID;

import com.ecommerce.api.shop.application.model.ShopPage;
import com.ecommerce.api.shop.application.model.ShopView;

public interface ShopPersistence {
    ShopPage registryPage(RegistryQuery query);

    ShopPage ownerPage(UUID ownerId, int page, int size);

    ShopView find(UUID id);

    ShopView findOwned(UUID id, UUID ownerId);

    ShopView insert(NewShop shop);

    ShopView update(UUID id, UUID actor, UpdateShop update);

    ShopView activate(UUID id, UUID actor, long expectedVersion);

    record RegistryQuery(
            int page, int size, String q, String status, String visibility, String sortBy, String sortDirection) {}

    record NewShop(UUID ownerId, String name, String slug, String description, UUID actor) {}

    record UpdateShop(String name, String slug, String description, String visibility, long expectedVersion) {}
}
