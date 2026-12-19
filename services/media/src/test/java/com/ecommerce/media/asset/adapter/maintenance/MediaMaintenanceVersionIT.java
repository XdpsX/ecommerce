package com.ecommerce.media.asset.adapter.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class MediaMaintenanceVersionIT {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6");

    @Test
    void validateAndPublicDeliveryExportAcceptTheFullyMigratedV5Schema() throws Exception {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();

        Path export = Files.createTempFile("media-public-delivery", ".json");
        try (var connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            UUID deleted = UUID.randomUUID();
            Instant now = Instant.now();
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO media_assets(id,uploader_administrator_id,status,media_type,byte_size,width,height,provider_public_id,created_at,updated_at,deleted_at,scope_type,expected_resource_type,expected_delivery_type) VALUES (?,?,'DELETED','image/png',8,2,2,?,?,?,?, 'PLATFORM','image','authenticated')")) {
                insert.setObject(1, deleted);
                insert.setObject(2, UUID.randomUUID());
                insert.setString(3, "legacy/deleted");
                insert.setTimestamp(4, Timestamp.from(now));
                insert.setTimestamp(5, Timestamp.from(now));
                insert.setTimestamp(6, Timestamp.from(now));
                insert.executeUpdate();
            }
            MediaMaintenance.validateDatabase(connection, "test-target");
            MediaMaintenance.exportPublicDelivery(connection, "test-target", export, "test-cloud");
            assertThat(Files.readString(export))
                    .contains("\"formatVersion\" : 1")
                    .contains(deleted.toString())
                    .contains("\"status\" : \"DELETED\"")
                    .contains("\"url\" : null");
        } finally {
            Files.deleteIfExists(export);
        }
    }

    @Test
    void classificationRejectsMismatchedCompletedIntentBeforeAnyScopeIsWritten() throws Exception {
        String schema = "media_classification_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.createStatement().execute("CREATE SCHEMA " + schema);
        }
        String baseUrl = POSTGRES.getJdbcUrl();
        String url = baseUrl + (baseUrl.contains("?") ? "&" : "?") + "currentSchema=" + schema;
        Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .target(MigrationVersion.fromVersion("3"))
                .load()
                .migrate();

        UUID assetId = UUID.randomUUID();
        UUID intentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID shopId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-16T00:00:00Z");
        try (var connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword())) {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO media_assets(id,uploader_administrator_id,status,media_type,byte_size,width,height,provider_public_id,provider_asset_id,created_at,updated_at,uploaded_at,version) VALUES (?,?,'READY','image/png',100,10,10,?,'legacy-asset',?,?,?,1)")) {
                insert.setObject(1, assetId);
                insert.setObject(2, ownerId);
                insert.setString(3, "legacy/asset");
                insert.setTimestamp(4, Timestamp.from(now));
                insert.setTimestamp(5, Timestamp.from(now));
                insert.setTimestamp(6, Timestamp.from(now));
                insert.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO media_upload_intents(id,owner_id,client_file_id,filename,declared_content_type,declared_size_bytes,policy_version,provider_public_id,state,created_at,signed_at,expires_at,media_id,provider_asset_id,final_resource_type,final_delivery_type,result_status,next_attempt_at,discovery_due_at) VALUES (?,?, 'old-file','legacy.png','image/png',100,'old-policy',?,'COMPLETED',?,?,?,?,?,'image','authenticated','READY',?,?)")) {
                insert.setObject(1, intentId);
                insert.setObject(2, ownerId);
                insert.setString(3, "legacy/direct");
                insert.setTimestamp(4, Timestamp.from(now));
                insert.setTimestamp(5, Timestamp.from(now));
                insert.setTimestamp(6, Timestamp.from(now.plusSeconds(900)));
                insert.setObject(7, assetId);
                insert.setString(8, "legacy-asset");
                insert.setTimestamp(9, Timestamp.from(now));
                insert.setTimestamp(10, Timestamp.from(now));
                insert.executeUpdate();
            }

            Path manifestPath = Files.createTempFile("media-classification", ".json");
            try {
                MediaMaintenance.exportClassification(connection, "test-target", manifestPath);
                MediaMaintenance.Manifest exported = MediaMaintenance.readManifest(manifestPath);
                List<MediaMaintenance.Classification> classified = new ArrayList<>();
                for (MediaMaintenance.Classification row : exported.rows()) {
                    boolean asset = "ASSET".equals(row.kind());
                    classified.add(new MediaMaintenance.Classification(
                            row.kind(),
                            row.id(),
                            row.rowFingerprint(),
                            asset ? "PLATFORM" : "SHOP",
                            asset ? null : shopId,
                            "image",
                            "authenticated",
                            "authenticated",
                            "reviewed migration provenance"));
                }
                MediaMaintenance.Manifest mismatched = new MediaMaintenance.Manifest(
                        exported.formatVersion(),
                        exported.targetFingerprint(),
                        exported.schemaVersion(),
                        exported.inventoryHash(),
                        classified);

                assertThatThrownBy(() -> MediaMaintenance.validateManifest(connection, "test-target", mismatched))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("conflicting scope");
                try (var result = connection
                        .createStatement()
                        .executeQuery("SELECT (SELECT COUNT(*) FROM media_assets WHERE scope_type IS NOT NULL) + "
                                + "(SELECT COUNT(*) FROM media_upload_intents WHERE scope_type IS NOT NULL)")) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getInt(1)).isZero();
                }
            } finally {
                Files.deleteIfExists(manifestPath);
            }
        }
    }
}
