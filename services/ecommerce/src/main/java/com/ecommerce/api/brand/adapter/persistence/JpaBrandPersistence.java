package com.ecommerce.api.brand.adapter.persistence;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.brand.application.exception.BrandException;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandFilter;
import com.ecommerce.api.brand.application.model.BrandPageData;
import com.ecommerce.api.brand.application.port.BrandPersistence;

@Repository
public class JpaBrandPersistence implements BrandPersistence {
    private static final String FILTER = "(CAST(:term AS text) IS NULL OR "
            + "POSITION(normalize(casefold(normalize(CAST(:term AS text), NFC) COLLATE pg_unicode_fast), NFC) IN "
            + "normalize(casefold(normalize(name, NFC) COLLATE pg_unicode_fast), NFC)) > 0 "
            + "OR POSITION(lower(CAST(:term AS text)) IN lower(slug)) > 0) "
            + "AND (CAST(:status AS text) IS NULL OR status = CAST(:status AS varchar)) "
            + "AND (CAST(:visibility AS text) IS NULL OR visibility = CAST(:visibility AS varchar))";

    private final EntityManager entityManager;
    private final SpringDataBrandRepository repository;

    public JpaBrandPersistence(EntityManager entityManager, SpringDataBrandRepository repository) {
        this.entityManager = entityManager;
        this.repository = repository;
    }

    @Override
    public BrandPageData findPage(BrandFilter filter, int page, int size) {
        long offset = (long) page * size;
        long count = count(filter);
        if (offset > Integer.MAX_VALUE || offset >= count) return new BrandPageData(List.of(), count, page, size);
        String order = switch (filter.sortBy()) {
            case "name" -> "normalize(casefold(normalize(name, NFC) COLLATE pg_unicode_fast), NFC) COLLATE \"C\"";
            case "updatedAt" -> "updated_at";
            case "createdAt" -> "created_at";
            default -> throw new IllegalArgumentException("Unsupported Brand sort field.");
        };
        String direction = "asc".equals(filter.sortDirection()) ? "ASC" : "DESC";
        @SuppressWarnings("unchecked")
        List<BrandEntity> entities = entityManager
                .createNativeQuery(
                        "SELECT * FROM brands WHERE " + FILTER + " ORDER BY " + order + " " + direction
                                + ", id ASC LIMIT :limit OFFSET :offset",
                        BrandEntity.class)
                .setParameter("term", filter.term())
                .setParameter("status", filter.status())
                .setParameter("visibility", filter.visibility())
                .setParameter("limit", size)
                .setParameter("offset", (int) offset)
                .getResultList();
        return new BrandPageData(
                entities.stream().map(JpaBrandPersistence::data).toList(), count, page, size);
    }

    @Override
    public Optional<BrandData> findById(UUID id) {
        return repository.findById(id).map(JpaBrandPersistence::data);
    }

    @Override
    public BrandData save(BrandData brand) {
        try {
            if (brand.version() == null) {
                var values = values(brand);
                return data(repository.saveAndFlush(BrandEntity.create(values)));
            }
            BrandEntity entity = repository.findById(brand.id()).orElseThrow(JpaBrandPersistence::versionConflict);
            if (!java.util.Objects.equals(entity.version, brand.version())) throw versionConflict();
            boolean changed = entity.update(values(brand));
            if (!changed) {
                entityManager.lock(entity, LockModeType.OPTIMISTIC);
                entityManager.flush();
                return data(entity);
            }
            return data(repository.saveAndFlush(entity));
        } catch (ObjectOptimisticLockingFailureException | jakarta.persistence.OptimisticLockException exception) {
            throw versionConflict();
        }
    }

    @Override
    public void delete(BrandData brand) {
        try {
            BrandEntity entity = repository.findById(brand.id()).orElseThrow(JpaBrandPersistence::versionConflict);
            if (!java.util.Objects.equals(entity.version, brand.version())) throw versionConflict();
            repository.delete(entity);
            repository.flush();
        } catch (ObjectOptimisticLockingFailureException | jakarta.persistence.OptimisticLockException exception) {
            throw versionConflict();
        }
    }

    @Override
    public Set<String> findExistingSlugs(List<String> slugs) {
        if (slugs.isEmpty()) return Set.of();
        @SuppressWarnings("unchecked")
        List<String> existing = entityManager
                .createNativeQuery("SELECT slug FROM brands WHERE slug IN (:slugs)")
                .setParameter("slugs", slugs)
                .getResultList();
        return new HashSet<>(existing);
    }

    private long count(BrandFilter filter) {
        return ((Number) entityManager
                        .createNativeQuery("SELECT count(*) FROM brands WHERE " + FILTER)
                        .setParameter("term", filter.term())
                        .setParameter("status", filter.status())
                        .setParameter("visibility", filter.visibility())
                        .getSingleResult())
                .longValue();
    }

    private static BrandEntity.BrandDataValues values(BrandData brand) {
        return new BrandEntity.BrandDataValues(
                brand.id(),
                brand.name(),
                brand.slug(),
                brand.description(),
                brand.logoAssetId(),
                brand.status(),
                brand.visibility(),
                brand.updatedAt(),
                brand.updatedBy());
    }

    private static BrandData data(BrandEntity entity) {
        return new BrandData(
                entity.id,
                entity.name,
                entity.slug,
                entity.description,
                entity.logoAssetId,
                entity.status,
                entity.visibility,
                entity.version,
                entity.createdAt,
                entity.createdBy,
                entity.updatedAt,
                entity.updatedBy);
    }

    private static BrandException versionConflict() {
        return new BrandException(BrandException.Kind.BRAND_VERSION_CONFLICT, "The Brand has changed.");
    }
}
