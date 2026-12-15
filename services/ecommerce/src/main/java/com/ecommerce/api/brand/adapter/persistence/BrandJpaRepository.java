package com.ecommerce.api.brand.adapter.persistence;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Repository;

import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class BrandJpaRepository {
    private final EntityManager entityManager;
    private final SpringDataBrandRepository repository;

    public Optional<BrandData> findById(UUID id) {
        return repository.findById(id).map(BrandEntity::toData);
    }

    public BrandData save(BrandData brand) {
        if (brand.version() == null) {
            return repository.saveAndFlush(BrandEntity.create(brand)).toData();
        }
        BrandEntity entity = repository
                .findById(brand.id())
                .orElseThrow(() -> new BusinessException(BrandError.BRAND_VERSION_CONFLICT));
        if (!java.util.Objects.equals(entity.version, brand.version()))
            throw new BusinessException(BrandError.BRAND_VERSION_CONFLICT);
        if (!entity.update(brand)) {
            entityManager.lock(entity, LockModeType.OPTIMISTIC);
            entityManager.flush();
            return entity.toData();
        }
        repository.flush();
        return entity.toData();
    }

    public void delete(BrandData brand) {
        BrandEntity entity = repository
                .findById(brand.id())
                .orElseThrow(() -> new BusinessException(BrandError.BRAND_VERSION_CONFLICT));
        if (!java.util.Objects.equals(entity.version, brand.version()))
            throw new BusinessException(BrandError.BRAND_VERSION_CONFLICT);
        repository.delete(entity);
        repository.flush();
    }
}
