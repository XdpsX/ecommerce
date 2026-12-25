package com.ecommerce.api.product.service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.product.dto.ProductOptionsRequest;
import com.ecommerce.api.product.dto.ProductOptionsView;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.exception.SkuError;
import com.ecommerce.api.product.repository.ProductOptionsRepository;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shop.application.service.ShopService;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupItem;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupQuery;
import com.ecommerce.api.variantoption.application.model.VariantValueLookupItem;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductOptionsService {
    private final ProductRepository products;
    private final ProductOptionsRepository productOptions;
    private final VariantOptionService variantOptions;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProductOptionsView get(UUID shopId, UUID productId, UUID actor) {
        shops.ownedDetail(shopId, actor);
        var product = products.findScoped(shopId, productId).orElseThrow(ProductOptionsService::productNotFound);
        return new ProductOptionsView(productId, product.getVersion(), productOptions.find(productId));
    }

    public ProductOptionsView update(UUID shopId, UUID productId, ProductOptionsRequest input, UUID actor) {
        return writeTransaction().execute(status -> {
            products.setLocalWriteTimeouts();
            shops.ownedDetail(shopId, actor);
            var locked = products.lockScoped(shopId, productId).orElseThrow(ProductOptionsService::productNotFound);
            if (locked.version() != input.expectedVersion())
                throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
            List<UUID> current = productOptions.find(productId).stream()
                    .map(ProductOptionsView.Option::id)
                    .toList();
            List<UUID> requested = input.optionIds();
            if (current.equals(requested))
                return new ProductOptionsView(productId, locked.version(), productOptions.find(productId));
            if (!"DRAFT".equals(locked.publicationStatus()) || productOptions.hasActiveSkus(productId))
                throw new BusinessException(SkuError.SKU_CONFIGURATION_CONFLICT);
            var retained = new HashSet<>(current);
            List<UUID> added = requested.stream()
                    .filter(optionId -> !retained.contains(optionId))
                    .toList();
            if (!variantOptions.lockAssignableOptions(added))
                throw new BusinessException(SkuError.SKU_SELECTION_NOT_ELIGIBLE);
            productOptions.replace(productId, requested);
            long version = products.advanceVersion(shopId, productId, locked.version(), actor, Instant.now())
                    .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT));
            return new ProductOptionsView(productId, version, productOptions.find(productId));
        });
    }

    @Transactional(readOnly = true)
    public Page<VariantOptionLookupItem> lookupOptions(UUID shopId, UUID actor, VariantOptionLookupQuery query) {
        shops.ownedDetail(shopId, actor);
        return variantOptions.lookupOptions(query);
    }

    @Transactional(readOnly = true)
    public Page<VariantValueLookupItem> lookupValues(
            UUID shopId, UUID optionId, UUID actor, VariantOptionLookupQuery query) {
        shops.ownedDetail(shopId, actor);
        return variantOptions.lookupValues(optionId, query);
    }

    private TransactionTemplate writeTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        return transaction;
    }

    private static BusinessException productNotFound() {
        return new BusinessException(ProductError.PRODUCT_NOT_FOUND);
    }
}
