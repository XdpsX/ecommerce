package com.ecommerce.api.variantoption.adapter.persistence;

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
class VariantOptionMigrationIT {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6");

    @Test
    void upgradesV3WithExistingCategoryAndBrandRowsWithoutChangingThem() {
        String schema = "variant_option_upgrade_it";
        String url = POSTGRES.getJdbcUrl() + "&currentSchema=" + schema;
        Flyway v3 = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("3"))
                .load();
        v3.migrate();
        JdbcTemplate jdbc =
                new JdbcTemplate(new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()));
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

        Flyway latest = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .load();
        latest.migrate();

        assertThat(jdbc.queryForObject("SELECT slug FROM categories WHERE id = ?", String.class, category))
                .isEqualTo("existing-category");
        assertThat(jdbc.queryForObject("SELECT slug FROM brands WHERE id = ?", String.class, brand))
                .isEqualTo("existing-brand");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM variant_options", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM variant_option_values", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '4' AND success = TRUE",
                        Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT is_deferrable = 'YES' AND initially_deferred = 'NO' FROM information_schema.table_constraints "
                                + "WHERE constraint_schema = ? AND table_name = 'variant_option_values' "
                                + "AND constraint_name = 'variant_option_values_position_unique'",
                        Boolean.class,
                        schema))
                .isTrue();
    }
}
