package com.ecommerce.api.shop.application.service;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shop.adapter.persistence.ShopRepository;
import com.ecommerce.api.shop.application.exception.ShopError;
import com.ecommerce.api.shop.application.model.ShopActivateRequest;
import com.ecommerce.api.shop.application.model.ShopCreateRequest;
import com.ecommerce.api.shop.application.model.ShopOwnedPageQuery;
import com.ecommerce.api.shop.application.model.ShopRegistryQuery;
import com.ecommerce.api.shop.application.model.ShopUpdateRequest;
import com.ecommerce.api.shop.application.model.ShopView;
import com.ecommerce.api.shop.application.port.OwnerEligibilityVerifier;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ShopService {
    private final ShopRepository shops;
    private final OwnerEligibilityVerifier ownerVerifier;

    public Page<ShopView> registry(ShopRegistryQuery input) {
        return shops.registryPage(input);
    }

    public Page<ShopView> owned(UUID ownerId, ShopOwnedPageQuery query) {
        return shops.ownerPage(ownerId, query);
    }

    public ShopView detail(UUID id) {
        return shops.find(id);
    }

    public ShopView ownedDetail(UUID id, UUID ownerId) {
        return shops.findOwned(id, ownerId);
    }

    public ShopView create(ShopCreateRequest input, UUID actor, String token) {
        ownerVerifier.verify(input.ownerId(), token);
        return shops.insert(input.ownerId(), input.name(), input.slug(), input.description(), actor);
    }

    public ShopView update(UUID id, ShopUpdateRequest input, UUID actor) {
        return shops.update(
                id,
                actor,
                input.name(),
                input.slug(),
                input.description(),
                input.visibility().name(),
                input.expectedVersion());
    }

    public ShopView updateOwned(UUID id, ShopUpdateRequest input, UUID actor) {
        return shops.updateOwned(
                id,
                actor,
                input.name(),
                input.slug(),
                input.description(),
                input.visibility().name(),
                input.expectedVersion());
    }

    public ShopView activate(UUID id, ShopActivateRequest input, UUID actor, String token) {
        long expectedVersion = input.expectedVersion();
        ShopView snapshot = shops.find(id);
        if (snapshot.version() != expectedVersion) {
            throw new BusinessException(ShopError.SHOP_VERSION_CONFLICT, "The Shop has changed.");
        }
        if (!"PENDING".equals(snapshot.status())) {
            throw new BusinessException(ShopError.SHOP_STATE_CONFLICT, "Only a pending Shop can be activated.");
        }
        ownerVerifier.verify(snapshot.ownerId(), token);
        return shops.activate(id, actor, expectedVersion);
    }

    public void checkAccess(UUID id, UUID ownerId) {
        shops.findOwned(id, ownerId);
    }
}
