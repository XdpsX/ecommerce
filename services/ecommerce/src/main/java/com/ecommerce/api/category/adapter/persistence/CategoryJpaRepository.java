package com.ecommerce.api.category.adapter.persistence;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.ecommerce.api.category.application.exception.CategoryError;
import com.ecommerce.api.category.application.model.CategoryData;
import com.ecommerce.api.shared.error.BusinessException;

public interface CategoryJpaRepository extends JpaRepository<CategoryEntity, UUID> {
    default List<CategoryData> findAllData() {
        return findAll().stream().map(CategoryEntity::toData).toList();
    }

    default Optional<CategoryData> findDataById(UUID id) {
        return findById(id).map(CategoryEntity::toData);
    }

    default CategoryData saveCategoryAndFlush(CategoryData data) {
        CategoryEntity entity;
        if (data.version() == null) {
            entity = CategoryEntity.create(
                    data.id(),
                    data.parentId(),
                    data.name(),
                    data.slug(),
                    data.description(),
                    data.imageAssetId(),
                    data.status(),
                    data.visibility(),
                    data.displayOrder(),
                    data.imageUrl(),
                    data.imageThumbnailUrl(),
                    data.imagePreviewUrl(),
                    data.updatedAt(),
                    data.updatedBy());
        } else {
            entity = findById(data.id()).orElseThrow();
            if (!Objects.equals(entity.version(), data.version())) throw versionConflict();
            entity.move(data.parentId(), data.displayOrder(), data.updatedAt(), data.updatedBy());
            entity.update(
                    data.name(),
                    data.slug(),
                    data.description(),
                    data.imageAssetId(),
                    data.imageUrl(),
                    data.imageThumbnailUrl(),
                    data.imagePreviewUrl(),
                    data.status(),
                    data.visibility(),
                    data.updatedAt(),
                    data.updatedBy());
        }
        return saveAndFlush(entity).toData();
    }

    default void flushCategories() {
        flush();
    }

    default void deleteCategory(CategoryData data) {
        delete(findById(data.id()).orElseThrow());
    }

    private static BusinessException versionConflict() {
        return new BusinessException(CategoryError.CATEGORY_VERSION_CONFLICT, "The category has changed.");
    }
}
