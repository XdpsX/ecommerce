package com.ecommerce.api.product.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.product.dto.SkuPriceRequest;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.exception.SkuError;
import com.ecommerce.api.product.repository.ProductOptionsRepository;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.product.repository.SkuQueryRepository;
import com.ecommerce.api.product.repository.SkuRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SkuPricingService {
    private final ProductRepository products;
    private final ProductOptionsRepository options;
    private final SkuRepository skus;
    private final SkuQueryRepository queries;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;
    private final Clock productClock;

    public SkuView update(UUID shopId, UUID productId, UUID skuId, SkuPriceRequest input, UUID actor) {
        return writeTransaction().execute(status -> {
            products.setLocalWriteTimeouts();
            shops.ownedDetail(shopId, actor);
            var locked = products.lockScoped(shopId, productId)
                    .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_NOT_FOUND));
            if (locked.version() != input.expectedVersion())
                throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
            var sku = skus.findScoped(shopId, productId, skuId)
                    .orElseThrow(() -> new BusinessException(SkuError.SKU_NOT_FOUND));
            BigDecimal base = amount(input.basePrice());
            BigDecimal sale = amount(input.salePrice());
            if ((sale == null) != (input.saleStartsAt() == null)
                    || (sale == null) != (input.saleEndsAt() == null)
                    || (sale != null
                            && (base == null
                                    || sale.compareTo(base) >= 0
                                    || !input.saleStartsAt().isBefore(input.saleEndsAt())
                                    || input.saleStartsAt().getNano() % 1_000 != 0
                                    || input.saleEndsAt().getNano() % 1_000 != 0))) {
                throw new BusinessException(
                        CommonError.VALIDATION_FAILED, "The sale price and interval must be complete and valid.");
            }
            if ("ACTIVE".equals(sku.getStatus()) && base == null)
                throw new BusinessException(SkuError.SKU_PRICE_REQUIRED);
            Instant now = productClock.instant().truncatedTo(ChronoUnit.MICROS);
            boolean changed = sku.updatePrice(base, sale, input.saleStartsAt(), input.saleEndsAt(), now, actor);
            long version = locked.version();
            if (changed)
                version = products.advanceVersion(shopId, productId, locked.version(), actor, now)
                        .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT));
            return queries.findOne(
                    shopId,
                    productId,
                    skuId,
                    version,
                    now,
                    options.find(productId).stream()
                            .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                            .toList());
        });
    }

    private TransactionTemplate writeTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        return transaction;
    }

    private static BigDecimal amount(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
