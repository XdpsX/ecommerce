package com.ecommerce.api.shared.model;

import java.net.URI;
import java.util.UUID;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

public record PublicMediaImage(UUID id, String url, String thumbnailUrl, String previewUrl) {
    private static final Pattern IMAGE_PATH = Pattern.compile(
            "^/[A-Za-z0-9_-]{1,128}/image/upload/(?:c_limit,h_(?:96|480),w_(?:96|480)/)?[A-Za-z0-9_/%.-]+\\.(?:jpg|png)$");

    public static PublicMediaImage fromVerifiedMetadata(UUID assetId, JsonNode metadata) {
        return fromVerifiedMetadata(null, assetId, metadata);
    }

    public static PublicMediaImage fromVerifiedShopMetadata(UUID shopId, UUID assetId, JsonNode metadata) {
        if (shopId == null) throw new IllegalArgumentException("Media asset is not assignable.");
        return fromVerifiedMetadata(shopId, assetId, metadata);
    }

    private static PublicMediaImage fromVerifiedMetadata(UUID shopId, UUID assetId, JsonNode metadata) {
        JsonNode image = metadata.get("image");
        if (!assetId.toString().equals(metadata.path("id").stringValue())
                || !"READY".equals(metadata.path("status").stringValue())
                || !(shopId == null
                        ? "PLATFORM".equals(metadata.path("scope").stringValue())
                                && metadata.path("shopId").isNull()
                        : "SHOP".equals(metadata.path("scope").stringValue())
                                && shopId.toString()
                                        .equals(metadata.path("shopId").stringValue()))
                || image == null
                || !image.isObject()
                || !assetId.toString().equals(image.path("id").stringValue())) {
            throw new IllegalArgumentException("Media asset is not assignable.");
        }
        PublicMediaImage value = new PublicMediaImage(
                assetId,
                image.path("url").stringValue(),
                image.path("thumbnailUrl").stringValue(),
                image.path("previewUrl").stringValue());
        if (!valid(value)) throw new IllegalArgumentException("Media delivery information is invalid.");
        return value;
    }

    private static boolean valid(PublicMediaImage value) {
        String original = path(value.url());
        String thumbnail = path(value.thumbnailUrl());
        String preview = path(value.previewUrl());
        if (original == null || thumbnail == null || preview == null || original.contains("/c_limit,")) return false;
        int marker = original.indexOf("/image/upload/");
        if (marker < 0) return false;
        String prefix = original.substring(0, marker + 14);
        String suffix = original.substring(marker + 14);
        return thumbnail.equals(prefix + "c_limit,h_96,w_96/" + suffix)
                && preview.equals(prefix + "c_limit,h_480,w_480/" + suffix);
    }

    private static String path(String value) {
        try {
            URI uri = URI.create(value);
            String path = uri.getRawPath();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"res.cloudinary.com".equalsIgnoreCase(uri.getHost())
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null
                    || path == null
                    || path.contains("/../")
                    || !IMAGE_PATH.matcher(path).matches()) return null;
            return path;
        } catch (RuntimeException exception) {
            return null;
        }
    }
}
