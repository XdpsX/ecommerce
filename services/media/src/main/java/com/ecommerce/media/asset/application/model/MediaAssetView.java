package com.ecommerce.media.asset.application.model;

import java.time.Instant;
import java.util.UUID;

import com.ecommerce.media.asset.domain.MediaAsset;
import com.ecommerce.media.asset.domain.MediaScope;

public record MediaAssetView(
        UUID id,
        String status,
        String mediaType,
        long byteSize,
        int width,
        int height,
        UUID uploadedBy,
        Instant createdAt,
        Instant uploadedAt,
        MediaScope.Type scope,
        UUID shopId,
        PublicMediaImage image) {
    public static MediaAssetView from(MediaAsset asset, PublicMediaImage image) {
        return new MediaAssetView(
                asset.id(),
                asset.status().name(),
                asset.mediaType(),
                asset.byteSize(),
                asset.width(),
                asset.height(),
                asset.uploaderAdministratorId(),
                asset.createdAt(),
                asset.uploadedAt(),
                asset.scope().type(),
                asset.scope().shopId(),
                image);
    }
}
