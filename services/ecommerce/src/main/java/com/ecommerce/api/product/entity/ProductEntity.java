package com.ecommerce.api.product.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;

@Entity
@Table(name = "products")
@Getter
public class ProductEntity {
    @Id
    UUID id;

    @Column(name = "shop_id", nullable = false, updatable = false)
    UUID shopId;

    @Column(name = "category_id", nullable = false)
    UUID categoryId;

    @Column(name = "brand_id")
    UUID brandId;

    @Column(nullable = false, length = 200)
    String name;

    @Column(nullable = false, length = 200)
    String slug;

    @Column(length = 4000)
    String description;

    @Column(name = "publication_status", nullable = false, updatable = false)
    String publicationStatus = "DRAFT";

    @Version
    @Column(nullable = false)
    Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    Instant createdAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    UUID updatedBy;

    protected ProductEntity() {}

    public static ProductEntity create(
            UUID id,
            UUID shopId,
            UUID categoryId,
            UUID brandId,
            String name,
            String slug,
            String description,
            Instant now,
            UUID actor) {
        ProductEntity entity = new ProductEntity();
        entity.id = id;
        entity.shopId = shopId;
        entity.categoryId = categoryId;
        entity.brandId = brandId;
        entity.name = name;
        entity.slug = slug;
        entity.description = description;
        entity.createdAt = now;
        entity.createdBy = actor;
        entity.updatedAt = now;
        entity.updatedBy = actor;
        return entity;
    }

    public boolean update(
            UUID categoryId, UUID brandId, String name, String slug, String description, Instant now, UUID actor) {
        boolean changed = !this.categoryId.equals(categoryId)
                || !java.util.Objects.equals(this.brandId, brandId)
                || !this.name.equals(name)
                || !this.slug.equals(slug)
                || !java.util.Objects.equals(this.description, description);
        if (!changed) return false;
        this.categoryId = categoryId;
        this.brandId = brandId;
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.updatedAt = now;
        this.updatedBy = actor;
        return true;
    }
}
