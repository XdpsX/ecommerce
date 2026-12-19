package com.ecommerce.media.asset.adapter.maintenance;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class MediaMaintenanceClassificationTest {
    @Test
    void rejectsCompletedIntentWhoseClassificationConflictsWithItsLinkedAsset() {
        UUID assetId = UUID.randomUUID();
        UUID intentId = UUID.randomUUID();
        UUID shopId = UUID.randomUUID();
        var asset = classification("ASSET", assetId, "PLATFORM", null);
        var intent = classification("INTENT", intentId, "SHOP", shopId);

        assertThatThrownBy(
                        () -> MediaMaintenance.validateLinkedScopes(List.of(asset, intent), Map.of(intentId, assetId)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("conflicting scope");
    }

    private static MediaMaintenance.Classification classification(String kind, UUID id, String scope, UUID shopId) {
        return new MediaMaintenance.Classification(
                kind, id, "fingerprint", scope, shopId, "image", "authenticated", "authenticated", "reviewed");
    }
}
