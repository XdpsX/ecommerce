package com.ecommerce.api.product.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.dto.ProductPublicationStatus;
import com.ecommerce.api.product.entity.ProductEntity;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProductRepository {
    private final EntityManager entityManager;

    public Optional<LockedProduct> lockScoped(UUID shopId, UUID productId) {
        List<?> rows = entityManager
                .createNativeQuery(
                        "SELECT version, publication_status FROM products WHERE shop_id = :shopId AND id = :productId FOR UPDATE")
                .setParameter("shopId", shopId)
                .setParameter("productId", productId)
                .getResultList();
        return rows.stream().findFirst().map(raw -> {
            Object[] row = (Object[]) raw;
            return new LockedProduct(((Number) row[0]).longValue(), (String) row[1]);
        });
    }

    public Optional<Long> advanceVersion(UUID shopId, UUID productId, long expectedVersion, UUID actor, Instant now) {
        int updated = entityManager
                .createNativeQuery(
                        "UPDATE products SET version = version + 1, updated_at = :now, updated_by = :actor WHERE shop_id = :shopId AND id = :productId AND version = :version")
                .setParameter("now", now)
                .setParameter("actor", actor)
                .setParameter("shopId", shopId)
                .setParameter("productId", productId)
                .setParameter("version", expectedVersion)
                .executeUpdate();
        if (updated == 1) refreshManaged(productId);
        return updated == 1 ? Optional.of(expectedVersion + 1) : Optional.empty();
    }

    public ProductEntity refreshManaged(UUID productId) {
        ProductEntity product = entityManager.find(ProductEntity.class, productId);
        entityManager.refresh(product);
        return product;
    }

    public Optional<Long> transitionPublication(
            UUID shopId,
            UUID productId,
            long expectedVersion,
            ProductPublicationStatus target,
            UUID actor,
            Instant now) {
        int updated = entityManager
                .createNativeQuery(
                        "UPDATE products SET publication_status = :target, version = version + 1, updated_at = :now, updated_by = :actor WHERE shop_id = :shopId AND id = :productId AND version = :version")
                .setParameter("target", target.name())
                .setParameter("now", now)
                .setParameter("actor", actor)
                .setParameter("shopId", shopId)
                .setParameter("productId", productId)
                .setParameter("version", expectedVersion)
                .executeUpdate();
        if (updated == 1) refreshManaged(productId);
        return updated == 1 ? Optional.of(expectedVersion + 1) : Optional.empty();
    }

    public boolean hasActiveCompatiblePricedSku(UUID productId, UUID excludedSkuId) {
        String exclusion = excludedSkuId == null ? "" : " AND s.id <> :excludedSkuId";
        var query = entityManager
                .createNativeQuery(
                        "SELECT EXISTS (SELECT 1 FROM skus s WHERE s.product_id = :productId AND s.status = 'ACTIVE' AND s.base_price IS NOT NULL "
                                + exclusion
                                + " AND (SELECT count(*) FROM product_options po WHERE po.product_id = s.product_id) = "
                                + "(SELECT count(*) FROM sku_option_values sov WHERE sov.sku_id = s.id) AND NOT EXISTS "
                                + "(SELECT 1 FROM sku_option_values sov WHERE sov.sku_id = s.id AND NOT EXISTS "
                                + "(SELECT 1 FROM product_options po WHERE po.product_id = s.product_id AND po.option_id = sov.option_id)))")
                .setParameter("productId", productId);
        if (excludedSkuId != null) query.setParameter("excludedSkuId", excludedSkuId);
        return (Boolean) query.getSingleResult();
    }

    public void setLocalWriteTimeouts() {
        entityManager.createNativeQuery("SET LOCAL lock_timeout = '2s'").executeUpdate();
        entityManager.createNativeQuery("SET LOCAL statement_timeout = '10s'").executeUpdate();
    }

    public Optional<ProductEntity> findScoped(UUID shopId, UUID productId) {
        return entityManager
                .createQuery(
                        "select p from ProductEntity p where p.shopId = :shopId and p.id = :productId",
                        ProductEntity.class)
                .setParameter("shopId", shopId)
                .setParameter("productId", productId)
                .getResultList()
                .stream()
                .findFirst();
    }

    public ProductEntity saveAndFlush(ProductEntity product) {
        entityManager.persist(product);
        entityManager.flush();
        return product;
    }

    public ProductEntity flush(ProductEntity product) {
        entityManager.flush();
        return product;
    }

    public void verifyNoOpVersion(ProductEntity product) {
        entityManager.lock(product, LockModeType.OPTIMISTIC);
        entityManager.flush();
    }

    public List<String> existingSlugs(UUID shopId, List<String> candidates) {
        return entityManager
                .createQuery(
                        "select p.slug from ProductEntity p where p.shopId = :shopId and p.slug in :candidates",
                        String.class)
                .setParameter("shopId", shopId)
                .setParameter("candidates", candidates)
                .getResultList();
    }

    public record LockedProduct(long version, String publicationStatus) {}
}
