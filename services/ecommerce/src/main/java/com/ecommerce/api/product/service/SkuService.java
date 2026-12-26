package com.ecommerce.api.product.service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.product.dto.SkuBatchCreateRequest;
import com.ecommerce.api.product.dto.SkuBatchResult;
import com.ecommerce.api.product.dto.SkuCombinationLookupRequest;
import com.ecommerce.api.product.dto.SkuListQuery;
import com.ecommerce.api.product.dto.SkuPage;
import com.ecommerce.api.product.dto.SkuUpdateRequest;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.exception.SkuError;
import com.ecommerce.api.product.repository.ProductOptionsRepository;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.product.repository.SkuQueryRepository;
import com.ecommerce.api.product.repository.SkuRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shop.application.service.ShopService;
import com.ecommerce.api.variantoption.application.model.VariantSelection;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SkuService {
    private final ProductRepository products;
    private final ProductOptionsRepository options;
    private final SkuRepository skus;
    private final SkuQueryRepository queries;
    private final VariantOptionService variantOptions;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;
    private final Clock productClock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SkuPage list(UUID shopId, UUID productId, SkuListQuery query, UUID actor) {
        shops.ownedDetail(shopId, actor);
        var product = products.findScoped(shopId, productId).orElseThrow(SkuService::productNotFound);
        if (query.q() != null && query.exactCode() != null)
            throw new BusinessException(com.ecommerce.api.shared.error.CommonError.VALIDATION_FAILED);
        Instant asOf = productClock.instant();
        return queries.findPage(
                shopId,
                productId,
                query,
                product.getVersion(),
                asOf,
                options.find(productId).stream()
                        .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                        .toList());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SkuView get(UUID shopId, UUID productId, UUID skuId, UUID actor) {
        shops.ownedDetail(shopId, actor);
        var product = products.findScoped(shopId, productId).orElseThrow(SkuService::productNotFound);
        SkuView view = queries.findOne(
                shopId,
                productId,
                skuId,
                product.getVersion(),
                productClock.instant(),
                options.find(productId).stream()
                        .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                        .toList());
        if (view == null) throw new BusinessException(SkuError.SKU_NOT_FOUND);
        return view;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SkuView> findCombinations(
            UUID shopId, UUID productId, SkuCombinationLookupRequest request, UUID actor) {
        shops.ownedDetail(shopId, actor);
        var product = products.findScoped(shopId, productId).orElseThrow(SkuService::productNotFound);
        return queries.findCombinations(
                shopId,
                productId,
                request.combinationKeys().stream().distinct().toList(),
                product.getVersion(),
                productClock.instant(),
                options.find(productId).stream()
                        .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                        .toList());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SkuView> findShopCode(UUID shopId, String code, UUID actor) {
        shops.ownedDetail(shopId, actor);
        Instant asOf = productClock.instant();
        SkuView candidate = queries.findShopCode(shopId, code, asOf);
        if (candidate == null) return List.of();
        var product = products.findScoped(shopId, candidate.productId()).orElseThrow(SkuService::productNotFound);
        return List.of(queries.findOne(
                shopId,
                candidate.productId(),
                candidate.id(),
                product.getVersion(),
                asOf,
                options.find(candidate.productId()).stream()
                        .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                        .toList()));
    }

    public SkuBatchResult createBatch(UUID shopId, UUID productId, SkuBatchCreateRequest input, UUID actor) {
        return writeTransaction().execute(status -> {
            products.setLocalWriteTimeouts();
            shops.ownedDetail(shopId, actor);
            var locked = products.lockScoped(shopId, productId).orElseThrow(SkuService::productNotFound);
            checkVersion(locked.version(), input.expectedVersion());
            List<UUID> configured = options.find(productId).stream()
                    .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                    .toList();
            List<String> codes =
                    input.items().stream().map(SkuBatchCreateRequest.Item::code).toList();
            Set<String> combinations = new HashSet<>();
            List<List<SkuBatchCreateRequest.Selection>> selections = input.items().stream()
                    .map(item -> {
                        List<UUID> selectedOptions = item.selections().stream()
                                .map(SkuBatchCreateRequest.Selection::optionId)
                                .toList();
                        if (new HashSet<>(selectedOptions).size() != selectedOptions.size()
                                || !new HashSet<>(selectedOptions).equals(new HashSet<>(configured))) {
                            throw new BusinessException(SkuError.SKU_SELECTION_NOT_ELIGIBLE);
                        }
                        String key = item.selections().stream()
                                .sorted(java.util.Comparator.comparing(
                                        s -> s.optionId().toString()))
                                .map(s -> s.optionId() + "=" + s.valueId())
                                .collect(java.util.stream.Collectors.joining(";"));
                        if (!combinations.add(key)) throw new BusinessException(SkuError.SKU_COMBINATION_EXISTS);
                        return item.selections();
                    })
                    .toList();
            if (new HashSet<>(codes).size() != codes.size()
                    || !queries.existingCodes(shopId, codes).isEmpty())
                throw new BusinessException(SkuError.SKU_CODE_CONFLICT);
            List<String> keys = input.items().stream()
                    .map(item -> item.selections().stream()
                            .sorted(java.util.Comparator.comparing(
                                    s -> s.optionId().toString()))
                            .map(s -> s.optionId() + "=" + s.valueId())
                            .collect(java.util.stream.Collectors.joining(";")))
                    .toList();
            if (!queries.existingCombinations(productId, keys).isEmpty())
                throw new BusinessException(SkuError.SKU_COMBINATION_EXISTS);
            List<VariantSelection> requested = selections.stream()
                    .flatMap(List::stream)
                    .map(s -> new VariantSelection(s.optionId(), s.valueId()))
                    .distinct()
                    .toList();
            if (!variantOptions.lockAssignableSelections(requested))
                throw new BusinessException(SkuError.SKU_SELECTION_NOT_ELIGIBLE);
            Instant now = productClock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            List<UUID> ids =
                    input.items().stream().map(ignored -> UUID.randomUUID()).toList();
            List<com.ecommerce.api.product.entity.SkuEntity> entities = java.util.stream.IntStream.range(
                            0, input.items().size())
                    .mapToObj(i -> com.ecommerce.api.product.entity.SkuEntity.create(
                            ids.get(i),
                            shopId,
                            productId,
                            input.items().get(i).code(),
                            keys.get(i),
                            input.items().get(i).barcode(),
                            now,
                            actor))
                    .toList();
            skus.insertBatch(entities, selections);
            long version = products.advanceVersion(shopId, productId, locked.version(), actor, now)
                    .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT));
            List<SkuView> content = ids.stream()
                    .map(id -> queries.findOne(shopId, productId, id, version, now, configured))
                    .toList();
            return new SkuBatchResult(content, version, now);
        });
    }

    public SkuView update(UUID shopId, UUID productId, UUID skuId, SkuUpdateRequest input, UUID actor) {
        return writeTransaction().execute(status -> {
            products.setLocalWriteTimeouts();
            shops.ownedDetail(shopId, actor);
            var locked = products.lockScoped(shopId, productId).orElseThrow(SkuService::productNotFound);
            checkVersion(locked.version(), input.expectedVersion());
            var sku = skus.findScoped(shopId, productId, skuId)
                    .orElseThrow(() -> new BusinessException(SkuError.SKU_NOT_FOUND));
            if ("PUBLISHED".equals(locked.publicationStatus())
                    && "ACTIVE".equals(sku.getStatus())
                    && input.status() == com.ecommerce.api.shared.model.Status.INACTIVE
                    && !products.hasActiveCompatiblePricedSku(productId, skuId))
                throw new BusinessException(ProductError.PRODUCT_LAST_ACTIVE_SKU);
            if (input.status() == com.ecommerce.api.shared.model.Status.ACTIVE
                    && !com.ecommerce.api.shared.model.Status.ACTIVE.name().equals(sku.getStatus())) {
                if (sku.getBasePrice() == null) throw new BusinessException(SkuError.SKU_PRICE_REQUIRED);
                var configured = options.find(productId).stream()
                        .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                        .toList();
                List<VariantSelection> selected = queries.selectionIds(skuId).stream()
                        .map(s -> new VariantSelection(s.optionId(), s.valueId()))
                        .toList();
                if (selected.size() != configured.size()
                        || !new HashSet<>(selected.stream()
                                        .map(VariantSelection::optionId)
                                        .toList())
                                .equals(new HashSet<>(configured))
                        || !variantOptions.lockAssignableSelections(selected))
                    throw new BusinessException(SkuError.SKU_SELECTION_NOT_ELIGIBLE);
            }
            Instant now = productClock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            boolean changed = sku.update(input.barcode(), input.status(), now, actor);
            if (!changed)
                return queries.findOne(
                        shopId,
                        productId,
                        skuId,
                        locked.version(),
                        now,
                        options.find(productId).stream()
                                .map(com.ecommerce.api.product.dto.ProductOptionsView.Option::id)
                                .toList());
            long version = products.advanceVersion(shopId, productId, locked.version(), actor, now)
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

    private static void checkVersion(long current, long expected) {
        if (current != expected) throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
    }

    private static BusinessException productNotFound() {
        return new BusinessException(ProductError.PRODUCT_NOT_FOUND);
    }
}
