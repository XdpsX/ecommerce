package com.ecommerce.media.asset.adapter.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.ecommerce.media.asset.application.model.CanonicalImage;

class LegacyCatalogTransitionTest {
    private static final CanonicalImage IMAGE = new CanonicalImage(new byte[] {1, 2, 3}, "image/png", "png", 12, 10);
    private static final LegacyCatalogTransition.PlanRow SOURCE_ROW = new LegacyCatalogTransition.PlanRow(
            java.util.UUID.fromString("11111111-1111-4111-8111-111111111111"),
            "PLATFORM",
            null,
            1,
            "row-fingerprint",
            "legacy/source",
            "expected-source-asset",
            "image/png",
            3,
            12,
            10,
            true,
            "migration/catalog/11111111-1111-4111-8111-111111111111");

    @Test
    void uncertainOrInFlightUploadIsNeverAutomaticallyReplayed() {
        assertThat(LegacyCatalogTransition.uploadPermitted("PLANNED")).isTrue();
        assertThat(LegacyCatalogTransition.uploadPermitted("UPLOAD_IN_FLIGHT")).isFalse();
        assertThat(LegacyCatalogTransition.uploadPermitted("UNCERTAIN")).isFalse();
        assertThat(LegacyCatalogTransition.uploadPermitted("PREPARED")).isFalse();
    }

    @Test
    void sourceMustMatchTheReviewedProviderIdentityBeforeItCanBeDownloaded() {
        Map<String, Object> inspected = Map.of(
                "public_id",
                SOURCE_ROW.sourcePublicId(),
                "asset_id",
                SOURCE_ROW.sourceAssetId(),
                "resource_type",
                "image",
                "type",
                "authenticated",
                "version",
                123L);

        assertThat(LegacyCatalogTransition.requireSourceIdentity(SOURCE_ROW, inspected))
                .isEqualTo(123L);
        assertThatThrownBy(() -> LegacyCatalogTransition.requireSourceIdentity(
                        SOURCE_ROW, Map.of("public_id", "legacy/source", "asset_id", "replacement-asset")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("source identity");

        Cloudinary cloudinary = new Cloudinary(ObjectUtils.asMap(
                "cloud_name", "test-cloud", "api_key", "test-key", "api_secret", "test-secret", "secure", true));
        assertThat(LegacyCatalogTransition.sourceUrl(cloudinary, "legacy/source", 123L)
                        .getPath())
                .contains("/v123/");
    }

    @Test
    void deterministicDestinationMustMatchTheEntireProviderAndCanonicalImageIdentity() {
        Map<String, Object> inspected = Map.of(
                "public_id", "migration/catalog/11111111-1111-4111-8111-111111111111",
                "asset_id", "provider-asset-1",
                "resource_type", "image",
                "type", "upload",
                "format", "png",
                "bytes", 3,
                "width", 12,
                "height", 10);

        String digest = LegacyCatalogTransition.sha256(IMAGE.bytes());
        assertThat(LegacyCatalogTransition.matches(
                        inspected,
                        "migration/catalog/11111111-1111-4111-8111-111111111111",
                        IMAGE,
                        digest,
                        IMAGE.bytes()))
                .isTrue();
        assertThat(LegacyCatalogTransition.matches(
                        inspected, "migration/catalog/another-id", IMAGE, digest, IMAGE.bytes()))
                .isFalse();
        assertThat(LegacyCatalogTransition.matches(
                        Map.of("public_id", "migration/catalog/11111111-1111-4111-8111-111111111111"),
                        "migration/catalog/11111111-1111-4111-8111-111111111111",
                        IMAGE,
                        digest,
                        IMAGE.bytes()))
                .isFalse();
    }

    @Test
    void anExistingDestinationMustHaveTheCheckpointedCanonicalContentDigest() {
        Map<String, Object> inspected = Map.of(
                "public_id", "migration/catalog/11111111-1111-4111-8111-111111111111",
                "asset_id", "provider-asset-1",
                "resource_type", "image",
                "type", "upload",
                "format", "png",
                "bytes", 3,
                "width", 12,
                "height", 10);
        String expectedDigest = LegacyCatalogTransition.sha256(new byte[] {1, 2, 3});

        assertThat(LegacyCatalogTransition.matches(
                        inspected,
                        "migration/catalog/11111111-1111-4111-8111-111111111111",
                        IMAGE,
                        expectedDigest,
                        new byte[] {1, 2, 3}))
                .isTrue();
        assertThat(LegacyCatalogTransition.matches(
                        inspected,
                        "migration/catalog/11111111-1111-4111-8111-111111111111",
                        IMAGE,
                        expectedDigest,
                        new byte[] {3, 2, 1}))
                .isFalse();
    }
}
