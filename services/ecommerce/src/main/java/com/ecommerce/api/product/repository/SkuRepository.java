package com.ecommerce.api.product.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.dto.SkuBatchCreateRequest.Selection;
import com.ecommerce.api.product.entity.SkuEntity;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class SkuRepository {
    private final EntityManager entityManager;

    public Optional<SkuEntity> findScoped(UUID shopId, UUID productId, UUID skuId) {
        return entityManager
                .createQuery(
                        "select s from SkuEntity s where s.shopId = :shopId and s.productId = :productId and s.id = :skuId",
                        SkuEntity.class)
                .setParameter("shopId", shopId)
                .setParameter("productId", productId)
                .setParameter("skuId", skuId)
                .getResultList()
                .stream()
                .findFirst();
    }

    public void insertBatch(List<SkuEntity> skus, List<List<Selection>> selections) {
        for (SkuEntity sku : skus) entityManager.persist(sku);
        entityManager.flush();
        for (int i = 0; i < skus.size(); i++) {
            for (Selection selection : selections.get(i)) {
                entityManager
                        .createNativeQuery(
                                "INSERT INTO sku_option_values(sku_id, option_id, value_id) VALUES (:skuId, :optionId, :valueId)")
                        .setParameter("skuId", skus.get(i).getId())
                        .setParameter("optionId", selection.optionId())
                        .setParameter("valueId", selection.valueId())
                        .executeUpdate();
            }
        }
    }

    public void flush(SkuEntity sku) {
        entityManager.flush();
    }
}
