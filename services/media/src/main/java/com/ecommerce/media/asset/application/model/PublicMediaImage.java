package com.ecommerce.media.asset.application.model;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.ecommerce.media.asset.domain.AssetStatus;
import com.ecommerce.media.asset.domain.MediaAsset;

/** Media-generated, stable public delivery information for a verified READY image. */
public record PublicMediaImage(UUID id, String url, String thumbnailUrl, String previewUrl) {
    public static PublicMediaImage fromReady(MediaAsset asset, String cloudName) {
        if (asset == null
                || asset.status() != AssetStatus.READY
                || !"image".equals(asset.expectedResourceType())
                || !"upload".equals(asset.expectedDeliveryType())
                || asset.providerPublicId() == null
                || cloudName == null
                || !cloudName.matches("[A-Za-z0-9_-]{1,128}")) {
            return null;
        }
        String format = "image/jpeg".equals(asset.mediaType()) ? "jpg" : "png";
        String encodedId = java.util.Arrays.stream(asset.providerPublicId().split("/", -1))
                .map(PublicMediaImage::encode)
                .collect(java.util.stream.Collectors.joining("/"));
        String root = "https://res.cloudinary.com/" + cloudName + "/image/upload/";
        String original = root + encodedId + "." + format;
        return new PublicMediaImage(
                asset.id(),
                original,
                root + "c_limit,h_96,w_96/" + encodedId + "." + format,
                root + "c_limit,h_480,w_480/" + encodedId + "." + format);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
