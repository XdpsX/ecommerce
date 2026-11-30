package com.ecommerce.media.asset.application.port;

import java.time.Instant;
import java.util.UUID;

import com.ecommerce.media.asset.application.model.CanonicalImage;

public interface MediaStorage {
    String allocateObjectKey(UUID mediaId);

    StoredAsset upload(String publicId, CanonicalImage image);

    StoredAsset inspect(String publicId);

    String downloadLink(String publicId, String format, Instant expiresAt);

    default String variantDownloadLink(String publicId, String format, Instant expiresAt, ImageVariant variant) {
        throw new UnsupportedOperationException("The configured storage does not support private variants.");
    }

    enum ImageVariant {
        CATEGORY_THUMBNAIL("c_limit,h_96,w_96"),
        CATEGORY_PREVIEW("c_limit,h_480,w_480");

        private final String transformation;

        ImageVariant(String transformation) {
            this.transformation = transformation;
        }

        public String transformation() {
            return transformation;
        }
    }

    DeleteResult delete(String publicId);

    record StoredAsset(String assetId, String publicId, String resourceType, String deliveryType, String format) {}

    enum DeleteResult {
        DELETED,
        NOT_FOUND
    }
}
