package com.ecommerce.api.product.service;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.product.adapter.http.ProductMediaClient;
import com.ecommerce.api.product.dto.ProductGalleryRequest;
import com.ecommerce.api.product.dto.ProductGalleryView;
import com.ecommerce.api.product.dto.ProductGalleryView.Entry;
import com.ecommerce.api.product.dto.ProductOptionsView;
import com.ecommerce.api.product.dto.SkuImageRequest;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.exception.ProductGalleryError;
import com.ecommerce.api.product.exception.SkuError;
import com.ecommerce.api.product.repository.ProductGalleryRepository;
import com.ecommerce.api.product.repository.ProductOptionsRepository;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.product.repository.SkuQueryRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shared.error.MediaDependencyException;
import com.ecommerce.api.shared.model.PublicMediaImage;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductGalleryService {
    private final ProductRepository products;
    private final ProductGalleryRepository gallery;
    private final ProductOptionsRepository options;
    private final SkuQueryRepository skus;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;
    private final Clock productClock;
    private final ProductMediaClient media;

    public ProductGalleryView get(UUID shopId, UUID productId, UUID actor) {
        TransactionTemplate read = new TransactionTemplate(transactionManager);
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return read.execute(status -> {
            shops.ownedDetail(shopId, actor);
            var product = products.findScoped(shopId, productId)
                    .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_NOT_FOUND));
            return new ProductGalleryView(productId, product.getVersion(), gallery.find(productId), 0);
        });
    }

    public ProductGalleryView update(
            UUID shopId, UUID productId, ProductGalleryRequest request, UUID actor, String token) {
        ProductGalleryView baseline = get(shopId, productId, actor);
        if (baseline.version() != request.expectedVersion())
            throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
        Map<UUID, Entry> existing = new HashMap<>();
        baseline.entries().forEach(entry -> existing.put(entry.id(), entry));
        Map<UUID, PublicMediaImage> verified = new HashMap<>();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        for (var entry : request.entries()) {
            Entry previous = entry.id() == null ? null : existing.get(entry.id());
            if (entry.id() != null && previous == null) throw invalid();
            if ((previous == null || !previous.mediaId().equals(entry.mediaId()))
                    && !verified.containsKey(entry.mediaId())) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new MediaDependencyException();
                verified.put(
                        entry.mediaId(),
                        media.requireShopReadyImage(shopId, entry.mediaId(), token, Duration.ofNanos(remaining)));
            }
        }
        return replaceVerified(shopId, productId, request, actor, verified);
    }

    ProductGalleryView replaceVerified(
            UUID shopId,
            UUID productId,
            ProductGalleryRequest request,
            UUID actor,
            Map<UUID, PublicMediaImage> verifiedImages) {
        try {
            return writeTransaction().execute(status -> {
                var locked = lock(shopId, productId, request.expectedVersion(), actor);
                var current = gallery.find(productId);
                Map<UUID, Entry> existing = new HashMap<>();
                current.forEach(entry -> existing.put(entry.id(), entry));
                Set<UUID> retained = new HashSet<>();
                Set<UUID> mediaIds = new HashSet<>();
                var desired = new ArrayList<Entry>();
                for (var input : request.entries()) {
                    if (!mediaIds.add(input.mediaId()) || (input.id() != null && !retained.add(input.id())))
                        throw invalid();
                    Entry previous = input.id() == null ? null : existing.get(input.id());
                    if (input.id() != null && previous == null) throw invalid();
                    PublicMediaImage image =
                            previous != null && previous.mediaId().equals(input.mediaId())
                                    ? previous.image()
                                    : verifiedImages.get(input.mediaId());
                    if (image == null || !input.mediaId().equals(image.id())) throw invalid();
                    desired.add(new Entry(
                            previous == null ? UUID.randomUUID() : previous.id(),
                            input.mediaId(),
                            desired.size(),
                            image,
                            previous == null ? 0 : previous.skuReferenceCount()));
                }
                Set<UUID> removed = new HashSet<>(existing.keySet());
                removed.removeAll(retained);
                Set<UUID> clear = new HashSet<>(request.clearSkuImageEntryIds());
                if (clear.size() != request.clearSkuImageEntryIds().size() || !removed.containsAll(clear))
                    throw invalid();
                for (UUID entryId : removed) {
                    if (existing.get(entryId).skuReferenceCount() > 0 && !clear.contains(entryId))
                        throw new BusinessException(ProductGalleryError.PRODUCT_GALLERY_ENTRY_IN_USE);
                }
                if (current.equals(desired)) return new ProductGalleryView(productId, locked.version(), current, 0);
                Instant now = productClock.instant().truncatedTo(ChronoUnit.MICROS);
                int cleared = gallery.clearSkuImages(productId, clear, now, actor);
                removed.forEach(id -> gallery.remove(productId, id));
                desired.forEach(entry -> gallery.save(productId, entry, existing.containsKey(entry.id())));
                long version = advance(shopId, productId, locked.version(), actor, now);
                return new ProductGalleryView(productId, version, gallery.find(productId), cleared);
            });
        } catch (RuntimeException exception) {
            throw translate(exception);
        }
    }

    public SkuView updateSkuImage(UUID shopId, UUID productId, UUID skuId, SkuImageRequest request, UUID actor) {
        try {
            return writeTransaction().execute(status -> {
                var locked = lock(shopId, productId, request.expectedVersion(), actor);
                Instant now = productClock.instant().truncatedTo(ChronoUnit.MICROS);
                var configured = options.find(productId).stream()
                        .map(ProductOptionsView.Option::id)
                        .toList();
                if (skus.findOne(shopId, productId, skuId, locked.version(), now, configured) == null)
                    throw new BusinessException(SkuError.SKU_NOT_FOUND);
                if (request.galleryEntryId() != null
                        && gallery.find(productId).stream()
                                .noneMatch(entry -> entry.id().equals(request.galleryEntryId()))) throw invalid();
                int changed = gallery.updateSkuImage(shopId, productId, skuId, request.galleryEntryId(), now, actor);
                long version =
                        changed == 0 ? locked.version() : advance(shopId, productId, locked.version(), actor, now);
                return skus.findOne(shopId, productId, skuId, version, now, configured);
            });
        } catch (RuntimeException exception) {
            throw translate(exception);
        }
    }

    private ProductRepository.LockedProduct lock(UUID shopId, UUID productId, long expectedVersion, UUID actor) {
        products.setLocalWriteTimeouts();
        shops.ownedDetail(shopId, actor);
        var locked = products.lockScoped(shopId, productId)
                .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_NOT_FOUND));
        if (locked.version() != expectedVersion) throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
        return locked;
    }

    private long advance(UUID shopId, UUID productId, long version, UUID actor, Instant now) {
        return products.advanceVersion(shopId, productId, version, actor, now)
                .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT));
    }

    private TransactionTemplate writeTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        return transaction;
    }

    private static BusinessException invalid() {
        return new BusinessException(CommonError.VALIDATION_FAILED, "The gallery assignment is invalid.");
    }

    private static RuntimeException translate(RuntimeException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                String message = sql.getMessage() == null ? "" : sql.getMessage();
                if (message.contains("product_gallery_media_unique"))
                    return new BusinessException(ProductGalleryError.PRODUCT_GALLERY_MEDIA_IN_USE);
                if (message.contains("skus_product_gallery_entry_fk"))
                    return new BusinessException(ProductGalleryError.PRODUCT_GALLERY_ENTRY_IN_USE);
                if ("55P03".equals(sql.getSQLState())
                        || "57014".equals(sql.getSQLState())
                        || "40P01".equals(sql.getSQLState()))
                    return new BusinessException(CommonError.WRITE_CONTENTION);
            }
        }
        return exception;
    }
}
