package com.ecommerce.api.product.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.entity.ProductEntity;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProductRepository {
    private final EntityManager entityManager;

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
}
