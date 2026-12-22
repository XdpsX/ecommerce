package com.ecommerce.media.asset.adapter.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.ecommerce.media.asset.domain.MediaAsset;

@Entity
@Table(name = "media_assets")
class MediaAssetEntity {
    @Id
    UUID id;

    @Column(name = "uploader_administrator_id", nullable = false)
    UUID uploaderAdministratorId;

    @Column(nullable = false)
    String status;

    @Column(name = "media_type", nullable = false)
    String mediaType;

    @Column(name = "byte_size", nullable = false)
    long byteSize;

    @Column(nullable = false)
    int width;

    @Column(nullable = false)
    int height;

    @Column(name = "provider_public_id", nullable = false)
    String providerPublicId;

    @Column(name = "provider_asset_id")
    String providerAssetId;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    @Column(name = "uploaded_at")
    Instant uploadedAt;

    @Column(name = "delete_requested_at")
    Instant deleteRequestedAt;

    @Column(name = "deleted_at")
    Instant deletedAt;

    @Column(name = "cleanup_attempts", nullable = false)
    int cleanupAttempts;

    @Column(name = "next_attempt_at")
    Instant nextAttemptAt;

    @Column(name = "lease_id")
    UUID leaseId;

    @Column(name = "lease_until")
    Instant leaseUntil;

    @Column(name = "last_error_category")
    String lastErrorCategory;

    @Column(nullable = false)
    long version;

    @Column(name = "scope_type", nullable = false)
    String scopeType;

    @Column(name = "shop_id")
    UUID shopId;

    @Column(name = "expected_resource_type", nullable = false)
    String expectedResourceType;

    @Column(name = "expected_delivery_type", nullable = false)
    String expectedDeliveryType;

    protected MediaAssetEntity() {}

    static MediaAssetEntity uploading(MediaAsset asset) {
        MediaAssetEntity entity = new MediaAssetEntity();
        entity.id = asset.id();
        entity.uploaderAdministratorId = asset.uploaderAdministratorId();
        entity.status = asset.status().name();
        entity.mediaType = asset.mediaType();
        entity.byteSize = asset.byteSize();
        entity.width = asset.width();
        entity.height = asset.height();
        entity.providerPublicId = asset.providerPublicId();
        entity.createdAt = asset.createdAt();
        entity.updatedAt = asset.createdAt();
        entity.version = asset.version();
        entity.scopeType = asset.scope().type().name();
        entity.shopId = asset.scope().shopId();
        entity.expectedResourceType = asset.expectedResourceType();
        entity.expectedDeliveryType = asset.expectedDeliveryType();
        return entity;
    }

    MediaAsset toDomain() {
        return new MediaAsset(
                id,
                uploaderAdministratorId,
                com.ecommerce.media.asset.domain.AssetStatus.valueOf(status),
                mediaType,
                byteSize,
                width,
                height,
                providerPublicId,
                providerAssetId,
                createdAt,
                uploadedAt,
                deleteRequestedAt,
                deletedAt,
                cleanupAttempts,
                nextAttemptAt,
                leaseId,
                leaseUntil,
                lastErrorCategory,
                version,
                new com.ecommerce.media.asset.domain.MediaScope(
                        com.ecommerce.media.asset.domain.MediaScope.Type.valueOf(scopeType), shopId),
                expectedResourceType,
                expectedDeliveryType);
    }
}
