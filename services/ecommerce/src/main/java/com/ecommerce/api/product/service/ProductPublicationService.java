package com.ecommerce.api.product.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.product.dto.ProductPublicationRequest;
import com.ecommerce.api.product.dto.ProductPublicationStatus;
import com.ecommerce.api.product.dto.ProductPublicationView;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shop.application.model.ShopView;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductPublicationService {
    private final ProductRepository products;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;
    private final Clock productClock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProductPublicationView get(UUID shopId, UUID productId, UUID actor) {
        ShopView shop = shops.ownedDetail(shopId, actor);
        var product = products.findScoped(shopId, productId).orElseThrow(ProductPublicationService::notFound);
        return view(
                productId,
                product.getVersion(),
                ProductPublicationStatus.valueOf(product.getPublicationStatus()),
                shop);
    }

    public ProductPublicationView update(UUID shopId, UUID productId, ProductPublicationRequest input, UUID actor) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        return transaction.execute(ignored -> {
            products.setLocalWriteTimeouts();
            ShopView shop = shops.ownedDetail(shopId, actor);
            var locked = products.lockScoped(shopId, productId).orElseThrow(ProductPublicationService::notFound);
            if (locked.version() != input.expectedVersion())
                throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
            ProductPublicationStatus current = ProductPublicationStatus.valueOf(locked.publicationStatus());
            ProductPublicationStatus target = input.publicationStatus();
            if (current == target) return view(productId, locked.version(), current, shop);
            if (current == ProductPublicationStatus.ARCHIVED && target == ProductPublicationStatus.PUBLISHED)
                throw new BusinessException(ProductError.PRODUCT_PUBLICATION_TRANSITION_INVALID);
            if (target == ProductPublicationStatus.PUBLISHED && !products.hasActiveCompatiblePricedSku(productId, null))
                throw new BusinessException(ProductError.PRODUCT_PUBLICATION_BLOCKED);
            long version = products.transitionPublication(
                            shopId,
                            productId,
                            locked.version(),
                            target,
                            actor,
                            productClock.instant().truncatedTo(ChronoUnit.MICROS))
                    .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT));
            return view(productId, version, target, shop);
        });
    }

    private ProductPublicationView view(UUID productId, long version, ProductPublicationStatus status, ShopView shop) {
        return new ProductPublicationView(
                productId,
                version,
                status,
                status == ProductPublicationStatus.PUBLISHED
                        && "ACTIVE".equals(shop.status())
                        && "PUBLIC".equals(shop.visibility()),
                products.hasActiveCompatiblePricedSku(productId, null) ? List.of() : List.of("NO_ACTIVE_PRICED_SKU"));
    }

    private static BusinessException notFound() {
        return new BusinessException(ProductError.PRODUCT_NOT_FOUND);
    }
}
