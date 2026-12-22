package com.ecommerce.api.shop.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class ShopMigrationIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Test
    void upgradesV1ThroughV4WithoutChangingCatalogRowsOrAppliedChecksums() {
        String schema = "shop_upgrade_it";
        String url = postgres.getJdbcUrl() + "&currentSchema=" + schema;
        Flyway v4 = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("4"))
                .load();
        v4.migrate();
        JdbcTemplate jdbc =
                new JdbcTemplate(new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword()));
        UUID actor = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update(
                "INSERT INTO categories(id, name, slug, status, visibility, display_order, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, 'Existing category', 'existing-category', 'ACTIVE', 'PUBLIC', 0, 0, ?, ?, ?, ?)",
                category,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
        jdbc.update(
                "INSERT INTO brands(id, name, slug, status, visibility, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, 'Existing Brand', 'existing-brand', 'ACTIVE', 'PUBLIC', 0, ?, ?, ?, ?)",
                brand,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
        var priorChecksums = jdbc.queryForList(
                "SELECT version, checksum FROM flyway_schema_history WHERE success AND version IN ('1','2','3','4') ORDER BY installed_rank");

        Flyway latest = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .load();
        latest.migrate();

        assertThat(
                        jdbc.queryForList(
                                "SELECT version, checksum FROM flyway_schema_history WHERE success AND version IN ('1','2','3','4') ORDER BY installed_rank"))
                .isEqualTo(priorChecksums);
        assertThat(jdbc.queryForObject("SELECT slug FROM categories WHERE id = ?", String.class, category))
                .isEqualTo("existing-category");
        assertThat(jdbc.queryForObject("SELECT slug FROM brands WHERE id = ?", String.class, brand))
                .isEqualTo("existing-brand");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '5' AND success = TRUE",
                        Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shops", Integer.class))
                .isZero();
    }
}
