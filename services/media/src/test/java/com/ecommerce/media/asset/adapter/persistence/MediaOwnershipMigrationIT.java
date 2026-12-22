package com.ecommerce.media.asset.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.DriverManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class MediaOwnershipMigrationIT {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6");

    @Test
    void v1AndV2RowsRequireExplicitClassificationBeforeImmutableV4Enforcement() throws Exception {
        String schema = "media_scope_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE SCHEMA " + schema);
        }
        String baseUrl = POSTGRES.getJdbcUrl();
        String url = baseUrl + (baseUrl.contains("?") ? "&" : "?") + "currentSchema=" + schema;
        Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .target(MigrationVersion.fromVersion("2"))
                .load()
                .migrate();

        UUID asset = UUID.randomUUID();
        UUID intent = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-16T00:00:00Z");
        try (var connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword())) {
            try (var insert = connection.prepareStatement(
                    "INSERT INTO media_assets(id,uploader_administrator_id,status,media_type,byte_size,width,height,provider_public_id,provider_asset_id,created_at,updated_at,uploaded_at,version) VALUES (?,?,'READY','image/png',100,10,10,?,'asset-1',?,?,?,1)")) {
                insert.setObject(1, asset);
                insert.setObject(2, owner);
                insert.setString(3, "legacy/asset");
                insert.setTimestamp(4, Timestamp.from(now));
                insert.setTimestamp(5, Timestamp.from(now));
                insert.setTimestamp(6, Timestamp.from(now));
                insert.executeUpdate();
            }
            try (var insert = connection.prepareStatement(
                    "INSERT INTO media_upload_intents(id,owner_id,client_file_id,filename,declared_content_type,declared_size_bytes,policy_version,provider_public_id,state,created_at,signed_at,expires_at,media_id,provider_asset_id,final_resource_type,final_delivery_type,result_status,next_attempt_at,discovery_due_at) VALUES (?,?, 'old-file','legacy.png','image/png',100,'old-policy',?,'COMPLETED',?,?,?,?,?,'image','authenticated','READY',?,?)")) {
                insert.setObject(1, intent);
                insert.setObject(2, owner);
                insert.setString(3, "legacy/direct");
                insert.setTimestamp(4, Timestamp.from(now));
                insert.setTimestamp(5, Timestamp.from(now));
                insert.setTimestamp(6, Timestamp.from(now.plusSeconds(900)));
                insert.setObject(7, asset);
                insert.setString(8, "asset-1");
                insert.setTimestamp(9, Timestamp.from(now));
                insert.setTimestamp(10, Timestamp.from(now));
                insert.executeUpdate();
            }
        }

        Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .target(MigrationVersion.fromVersion("3"))
                .load()
                .migrate();
        Flyway v4 = Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .target(MigrationVersion.fromVersion("4"))
                .load();
        assertThatThrownBy(v4::migrate).satisfies(exception -> {
            Throwable current = exception;
            while (current.getCause() != null) current = current.getCause();
            assertThat(current.getMessage()).contains("classification incomplete");
        });

        try (var connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection
                    .createStatement()
                    .execute(
                            "UPDATE media_assets SET scope_type='PLATFORM', expected_resource_type='image', expected_delivery_type='authenticated' WHERE id='"
                                    + asset + "'");
            connection
                    .createStatement()
                    .execute(
                            "UPDATE media_upload_intents SET scope_type='PLATFORM', expected_resource_type='image', expected_delivery_type='authenticated', discovery_delivery_type='authenticated' WHERE id='"
                                    + intent + "'");
            var count = connection.createStatement().executeQuery("SELECT count(*) FROM media_upload_quota_counters");
            assertThat(count.next()).isTrue();
            assertThat(count.getInt(1)).isZero();
        }
        v4.migrate();

        Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .target(MigrationVersion.fromVersion("5"))
                .load()
                .migrate();

        try (var connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword())) {
            var result = connection
                    .createStatement()
                    .executeQuery(
                            "SELECT i.owner_id, i.final_delivery_type, a.scope_type, a.version FROM media_upload_intents i JOIN media_assets a ON a.id=i.media_id WHERE i.id='"
                                    + intent + "'");
            assertThat(result.next()).isTrue();
            assertThat(result.getObject(1, UUID.class)).isEqualTo(owner);
            assertThat(result.getString(2)).isEqualTo("authenticated");
            assertThat(result.getString(3)).isEqualTo("PLATFORM");
            assertThat(result.getLong(4)).isEqualTo(1);
            assertThatThrownBy(() -> connection
                            .createStatement()
                            .execute("UPDATE media_assets SET scope_type='SHOP', shop_id='" + UUID.randomUUID()
                                    + "' WHERE id='" + asset + "'"))
                    .isInstanceOf(Exception.class);
            assertThatThrownBy(() -> connection
                            .createStatement()
                            .execute(
                                    "UPDATE media_assets SET expected_delivery_type='upload' WHERE id='" + asset + "'"))
                    .isInstanceOf(Exception.class);
            connection
                    .createStatement()
                    .execute("UPDATE media_upload_intents SET discovery_delivery_type='upload' WHERE id='" + intent
                            + "'");

            UUID transition = UUID.randomUUID();
            UUID operator = UUID.randomUUID();
            String manifestHash = "a".repeat(64);
            String targetFingerprint = "b".repeat(64);
            try (var apply = connection.prepareStatement(
                    "SELECT apply_media_provider_identity_transition(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                apply.setObject(1, transition);
                apply.setObject(2, asset);
                apply.setLong(3, 1);
                apply.setString(4, "legacy/asset");
                apply.setString(5, "asset-1");
                apply.setString(6, "migration/catalog/" + asset);
                apply.setString(7, "public-asset-1");
                apply.setString(8, "image/png");
                apply.setLong(9, 120);
                apply.setInt(10, 12);
                apply.setInt(11, 10);
                apply.setObject(12, operator);
                apply.setString(13, manifestHash);
                apply.setString(14, targetFingerprint);
                var switchedResult = apply.executeQuery();
                assertThat(switchedResult.next()).isTrue();
                assertThat(switchedResult.getLong(1)).isEqualTo(2);
            }
            var transitioned = connection
                    .createStatement()
                    .executeQuery(
                            "SELECT provider_public_id, provider_asset_id, expected_delivery_type, scope_type, version, media_type, byte_size, width FROM media_assets WHERE id='"
                                    + asset + "'");
            assertThat(transitioned.next()).isTrue();
            assertThat(transitioned.getString(1)).isEqualTo("migration/catalog/" + asset);
            assertThat(transitioned.getString(2)).isEqualTo("public-asset-1");
            assertThat(transitioned.getString(3)).isEqualTo("upload");
            assertThat(transitioned.getString(4)).isEqualTo("PLATFORM");
            assertThat(transitioned.getLong(5)).isEqualTo(2);
            assertThat(transitioned.getString(6)).isEqualTo("image/png");
            assertThat(transitioned.getLong(7)).isEqualTo(120);
            assertThat(transitioned.getInt(8)).isEqualTo(12);
            var audit = connection
                    .createStatement()
                    .executeQuery(
                            "SELECT operator_id, manifest_hash, target_fingerprint, old_public_id, old_asset_id, old_byte_size, switched_version FROM media_provider_identity_transition_audit WHERE transition_id='"
                                    + transition + "'");
            assertThat(audit.next()).isTrue();
            assertThat(audit.getObject(1, UUID.class)).isEqualTo(operator);
            assertThat(audit.getString(2).trim()).isEqualTo(manifestHash);
            assertThat(audit.getString(3).trim()).isEqualTo(targetFingerprint);
            assertThat(audit.getString(4)).isEqualTo("legacy/asset");
            assertThat(audit.getString(5)).isEqualTo("asset-1");
            assertThat(audit.getLong(6)).isEqualTo(100);
            assertThat(audit.getLong(7)).isEqualTo(2);
            assertThatThrownBy(() -> {
                        try (var update = connection.prepareStatement(
                                "UPDATE media_assets SET provider_public_id='migration/catalog/forged' WHERE id=?")) {
                            update.setObject(1, asset);
                            update.executeUpdate();
                        }
                    })
                    .hasMessageContaining("maintenance transition");
        }
    }
}
