package com.ecommerce.api.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class CatalogImageMaintenanceTest {
    @Test
    void verifiedUnavailableReferencesRemainClassifiedWithoutInventingPublicUrls() throws Exception {
        UUID deletedId = UUID.randomUUID();
        var deleted = unavailable(deletedId, "DELETED");
        var manifest = export(deleted);

        Map<UUID, CatalogImageMaintenance.DeliveryMapping> mappings = CatalogImageMaintenance.validateExport(manifest);
        CatalogImageMaintenance.requireReferencesClassified(Set.of(deletedId), mappings);

        assertThat(mappings.get(deletedId).url()).isNull();
        assertThat(mappings.get(deletedId).thumbnailUrl()).isNull();
        assertThat(mappings.get(deletedId).previewUrl()).isNull();
    }

    @Test
    void anUnclassifiedReferenceStillBlocksSnapshotImport() throws Exception {
        UUID unknownId = UUID.randomUUID();
        var mappings = CatalogImageMaintenance.validateExport(export(unavailable(UUID.randomUUID(), "DELETED")));

        assertThatThrownBy(() -> CatalogImageMaintenance.requireReferencesClassified(Set.of(unknownId), mappings))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("does not classify");
    }

    @Test
    void verifiedUnavailableReferenceMayRemainAnHonestPlaceholderInTheReceipt() throws Exception {
        UUID assetId = UUID.randomUUID();
        var reference = new CatalogImageMaintenance.Reference(
                "BRAND", UUID.randomUUID(), assetId, 3, UUID.randomUUID(), null, null, null, "snapshot-fingerprint");
        var mapping = unavailable(assetId, "MISSING_VERIFIED");
        var mappings = CatalogImageMaintenance.validateExport(export(mapping));

        assertThat(CatalogImageMaintenance.requireSnapshotsOrVerifiedUnavailable(List.of(reference), mappings))
                .isEqualTo(1);
        assertThatThrownBy(() ->
                        CatalogImageMaintenance.requireSnapshotsOrVerifiedUnavailable(List.of(reference), Map.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unclassified");
    }

    private static CatalogImageMaintenance.DeliveryMapping unavailable(UUID id, String status) throws Exception {
        return new CatalogImageMaintenance.DeliveryMapping(
                id, "PLATFORM", status, null, null, null, sha256(id + "|PLATFORM|" + status));
    }

    private static CatalogImageMaintenance.PublicDeliveryExport export(CatalogImageMaintenance.DeliveryMapping row)
            throws Exception {
        return new CatalogImageMaintenance.PublicDeliveryExport(
                1, "media-target", sha256(row.mediaId() + ":" + row.mappingFingerprint() + "\n"), List.of(row));
    }

    private static String sha256(String value) throws Exception {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
