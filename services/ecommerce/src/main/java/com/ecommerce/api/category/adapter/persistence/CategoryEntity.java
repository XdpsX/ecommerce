package com.ecommerce.api.category.adapter.persistence;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.ecommerce.api.category.application.model.CategoryData;

@Entity
@Table(name = "categories")
public class CategoryEntity {
    @Id
    UUID id;

    @Column(name = "parent_id")
    UUID parentId;

    @Column(nullable = false, length = 200)
    String name;

    @Column(nullable = false, length = 200, unique = true)
    String slug;

    @Column(length = 4000)
    String description;

    @Column(name = "image_asset_id")
    UUID imageAssetId;

    @Column(name = "image_url")
    String imageUrl;

    @Column(name = "image_thumbnail_url")
    String imageThumbnailUrl;

    @Column(name = "image_preview_url")
    String imagePreviewUrl;

    @Column(nullable = false, length = 16)
    String status;

    @Column(nullable = false, length = 16)
    String visibility;

    @Column(name = "display_order", nullable = false)
    int displayOrder;

    @Version
    @Column(nullable = false)
    Long version;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "created_by", nullable = false)
    UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    UUID updatedBy;

    protected CategoryEntity() {}

    public static CategoryEntity create(
            UUID id,
            UUID parentId,
            String name,
            String slug,
            String description,
            UUID imageAssetId,
            String status,
            String visibility,
            int displayOrder,
            String imageUrl,
            String imageThumbnailUrl,
            String imagePreviewUrl,
            Instant now,
            UUID actor) {
        CategoryEntity entity = new CategoryEntity();
        entity.id = id;
        entity.parentId = parentId;
        entity.name = name;
        entity.slug = slug;
        entity.description = description;
        entity.imageAssetId = imageAssetId;
        entity.imageUrl = imageUrl;
        entity.imageThumbnailUrl = imageThumbnailUrl;
        entity.imagePreviewUrl = imagePreviewUrl;
        entity.status = status;
        entity.visibility = visibility;
        entity.displayOrder = displayOrder;
        entity.createdAt = now;
        entity.createdBy = actor;
        entity.updatedAt = now;
        entity.updatedBy = actor;
        return entity;
    }

    public static CategoryEntity create(
            UUID id,
            UUID parentId,
            String name,
            String slug,
            String description,
            UUID imageAssetId,
            String status,
            String visibility,
            int displayOrder,
            Instant now,
            UUID actor) {
        return create(
                id,
                parentId,
                name,
                slug,
                description,
                imageAssetId,
                status,
                visibility,
                displayOrder,
                null,
                null,
                null,
                now,
                actor);
    }

    public void update(
            String name,
            String slug,
            String description,
            UUID imageAssetId,
            String imageUrl,
            String imageThumbnailUrl,
            String imagePreviewUrl,
            String status,
            String visibility,
            Instant now,
            UUID actor) {
        boolean changed = !this.name.equals(name)
                || !this.slug.equals(slug)
                || !Objects.equals(this.description, description)
                || !Objects.equals(this.imageAssetId, imageAssetId)
                || !Objects.equals(this.imageUrl, imageUrl)
                || !Objects.equals(this.imageThumbnailUrl, imageThumbnailUrl)
                || !Objects.equals(this.imagePreviewUrl, imagePreviewUrl)
                || !this.status.equals(status)
                || !this.visibility.equals(visibility);
        if (!changed) return;
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.imageAssetId = imageAssetId;
        this.imageUrl = imageUrl;
        this.imageThumbnailUrl = imageThumbnailUrl;
        this.imagePreviewUrl = imagePreviewUrl;
        this.status = status;
        this.visibility = visibility;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public void update(
            String name,
            String slug,
            String description,
            UUID imageAssetId,
            String status,
            String visibility,
            Instant now,
            UUID actor) {
        update(
                name,
                slug,
                description,
                imageAssetId,
                imageUrl,
                imageThumbnailUrl,
                imagePreviewUrl,
                status,
                visibility,
                now,
                actor);
    }

    public void move(UUID parentId, int displayOrder, Instant now, UUID actor) {
        if (Objects.equals(this.parentId, parentId) && this.displayOrder == displayOrder) return;
        this.parentId = parentId;
        this.displayOrder = displayOrder;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public UUID id() {
        return id;
    }

    public UUID parentId() {
        return parentId;
    }

    public String name() {
        return name;
    }

    public String slug() {
        return slug;
    }

    public String description() {
        return description;
    }

    public UUID imageAssetId() {
        return imageAssetId;
    }

    public String status() {
        return status;
    }

    public String visibility() {
        return visibility;
    }

    public int displayOrder() {
        return displayOrder;
    }

    public Long version() {
        return version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public UUID updatedBy() {
        return updatedBy;
    }

    public CategoryData toData() {
        return new CategoryData(
                id,
                parentId,
                name,
                slug,
                description,
                imageAssetId,
                status,
                visibility,
                displayOrder,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy,
                imageUrl,
                imageThumbnailUrl,
                imagePreviewUrl);
    }
}
