package com.ecommerce.media.asset.application.port;

import java.util.UUID;

import com.ecommerce.media.asset.application.model.CanonicalImage;

public interface MediaStorage {
    String allocateObjectKey(UUID mediaId);

    StoredAsset upload(String publicId, CanonicalImage image, String deliveryType);

    StoredAsset inspect(String publicId, String resourceType, String deliveryType);

    DeleteResult delete(String publicId, String resourceType, String deliveryType);

    record StoredAsset(String assetId, String publicId, String resourceType, String deliveryType, String format) {}

    enum DeleteResult {
        DELETED,
        NOT_FOUND
    }
}
