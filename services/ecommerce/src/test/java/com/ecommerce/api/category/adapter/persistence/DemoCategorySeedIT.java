package com.ecommerce.api.category.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

@Testcontainers
class DemoCategorySeedIT {
    private static final UUID ADMINISTRATOR_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6");

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrateAndCopySeed() throws Exception {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        POSTGRES.copyFileToContainer(
                MountableFile.forHostPath(
                        Path.of("../../tooling/scripts/demo-categories.sql").toAbsolutePath()),
                "/tmp/demo-categories.sql");
    }

    @BeforeEach
    void clearDisposableFixtureDatabase() {
        jdbc.execute("TRUNCATE TABLE products, categories CASCADE");
        jdbc.update("UPDATE category_structure_state SET revision = 0 WHERE singleton_id = 1");
    }

    @Test
    void insertsTheCategoryTreeAndAnExactRerunIsANoOp() throws Exception {
        assertThat(runSeed().getExitCode()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT revision FROM category_structure_state", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM categories WHERE status = 'INACTIVE' AND visibility = 'PRIVATE'",
                        Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM categories WHERE image_asset_id IS NOT NULL", Integer.class))
                .isZero();

        assertThat(runSeed().getExitCode()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT revision FROM category_structure_state", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void refusesEditedFixtureWithoutOverwritingIt() throws Exception {
        assertThat(runSeed().getExitCode()).isZero();
        jdbc.update("UPDATE categories SET name = 'Edited in Backoffice' WHERE slug = 'demo-cookware'");

        var result = runSeed();

        assertThat(result.getExitCode()).isNotZero();
        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE slug = 'demo-cookware'", String.class))
                .isEqualTo("Edited in Backoffice");
        assertThat(jdbc.queryForObject("SELECT revision FROM category_structure_state", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void refusesAnUnrelatedNonemptyHierarchyAtomically() throws Exception {
        jdbc.update(
                "INSERT INTO categories(id, parent_id, name, slug, status, visibility, display_order, version, "
                        + "created_at, created_by, updated_at, updated_by) VALUES (?, NULL, 'Existing', "
                        + "'unrelated-category', 'ACTIVE', 'PUBLIC', 0, 0, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP, ?)",
                UUID.randomUUID(),
                ADMINISTRATOR_ID,
                ADMINISTRATOR_ID);

        assertThat(runSeed().getExitCode()).isNotZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT revision FROM category_structure_state", Long.class))
                .isZero();
    }

    private org.testcontainers.containers.Container.ExecResult runSeed() throws Exception {
        return POSTGRES.execInContainer(
                "psql",
                "--no-psqlrc",
                "--set=ON_ERROR_STOP=1",
                "--set=admin_id=" + ADMINISTRATOR_ID,
                "--username=" + POSTGRES.getUsername(),
                "--dbname=" + POSTGRES.getDatabaseName(),
                "--file=/tmp/demo-categories.sql");
    }
}
