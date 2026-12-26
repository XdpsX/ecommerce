package com.ecommerce.api.product.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
class ProductMigrationIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Test
    void upgradesV6PreservingCatalogAndShopDataAndEnforcesProductIdentityAndReferences() {
        String schema = "product_migration_it";
        String url = postgres.getJdbcUrl() + "&currentSchema=" + schema;
        Flyway v6 = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("6"))
                .load();
        v6.migrate();

        JdbcTemplate jdbc =
                new JdbcTemplate(new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword()));
        UUID actor = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        UUID shop = UUID.randomUUID();
        UUID otherShop = UUID.randomUUID();
        Instant now = Instant.now();
        insertCategory(jdbc, category, actor, now);
        insertBrand(jdbc, brand, actor, now);
        insertShop(jdbc, shop, actor, now);
        insertShop(jdbc, otherShop, actor, now);
        List<?> priorChecksums = jdbc.queryForList(
                "SELECT version, checksum FROM flyway_schema_history WHERE success AND version IN ('1','2','3','4','5','6') ORDER BY installed_rank");

        Flyway latest = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .load();
        latest.migrate();

        assertThat(
                        jdbc.queryForList(
                                "SELECT version, checksum FROM flyway_schema_history WHERE success AND version IN ('1','2','3','4','5','6') ORDER BY installed_rank"))
                .isEqualTo(priorChecksums);
        assertThat(jdbc.queryForObject("SELECT owner_id FROM shops WHERE id = ?", UUID.class, shop))
                .isEqualTo(actor);
        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, category))
                .isEqualTo("Existing category");
        assertThat(jdbc.queryForObject("SELECT name FROM brands WHERE id = ?", String.class, brand))
                .isEqualTo("Existing Brand");

        UUID product = UUID.randomUUID();
        String name = "a".repeat(199) + "😀";
        String description = "😀".repeat(4000);
        insertProduct(jdbc, product, shop, category, brand, name, "scoped-slug", description, actor, now);

        assertThat(jdbc.queryForObject("SELECT char_length(name) FROM products WHERE id = ?", Integer.class, product))
                .isEqualTo(200);
        assertThat(jdbc.queryForObject(
                        "SELECT char_length(description) FROM products WHERE id = ?", Integer.class, product))
                .isEqualTo(4000);
        assertThat(jdbc.queryForObject("SELECT publication_status FROM products WHERE id = ?", String.class, product))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("SELECT name FROM products WHERE id = ?", String.class, product))
                .isEqualTo(name);

        UUID sameSlugOtherShop = UUID.randomUUID();
        insertProduct(
                jdbc,
                sameSlugOtherShop,
                otherShop,
                category,
                null,
                "Other shop product",
                "scoped-slug",
                null,
                actor,
                now);
        insertProduct(
                jdbc,
                UUID.randomUUID(),
                shop,
                category,
                null,
                "\u00a0NBSP remains\u00a0",
                "nbsp-preserved",
                null,
                actor,
                now);
        assertThatThrownBy(() -> insertProduct(
                        jdbc,
                        UUID.randomUUID(),
                        shop,
                        category,
                        null,
                        "Duplicate slug",
                        "scoped-slug",
                        null,
                        actor,
                        now))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> insertProduct(
                        jdbc,
                        UUID.randomUUID(),
                        shop,
                        category,
                        null,
                        "e\u0302\u0301",
                        "decomposed-name",
                        null,
                        actor,
                        now))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> insertProduct(
                        jdbc,
                        UUID.randomUUID(),
                        shop,
                        category,
                        null,
                        "Trimmed name",
                        "empty-description",
                        "",
                        actor,
                        now))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM categories WHERE id = ?", category))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM brands WHERE id = ?", brand))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM shops WHERE id = ?", shop))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE products SET shop_id = ? WHERE id = ?", otherShop, product))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE products SET created_by = ? WHERE id = ?", UUID.randomUUID(), product))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(
                        () -> jdbc.update("UPDATE products SET publication_status = 'INVALID' WHERE id = ?", product))
                .isInstanceOf(RuntimeException.class);
    }

    private static void insertCategory(JdbcTemplate jdbc, UUID id, UUID actor, Instant now) {
        jdbc.update(
                "INSERT INTO categories(id, name, slug, status, visibility, display_order, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, 'Existing category', 'existing-category', 'ACTIVE', 'PRIVATE', 0, 0, ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }

    private static void insertBrand(JdbcTemplate jdbc, UUID id, UUID actor, Instant now) {
        jdbc.update(
                "INSERT INTO brands(id, name, slug, status, visibility, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, 'Existing Brand', 'existing-brand', 'ACTIVE', 'PRIVATE', 0, ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }

    private static void insertShop(JdbcTemplate jdbc, UUID id, UUID actor, Instant now) {
        jdbc.update(
                "INSERT INTO shops(id, owner_id, name, slug, description, currency, status, visibility, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, 'Existing Shop', ?, NULL, 'VND', 'PENDING', 'PRIVATE', 0, ?, ?, ?, ?)",
                id,
                actor,
                "shop-" + id,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }

    private static void insertProduct(
            JdbcTemplate jdbc,
            UUID id,
            UUID shopId,
            UUID categoryId,
            UUID brandId,
            String name,
            String slug,
            String description,
            UUID actor,
            Instant now) {
        jdbc.update(
                "INSERT INTO products(id, shop_id, category_id, brand_id, name, slug, description, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                shopId,
                categoryId,
                brandId,
                name,
                slug,
                description,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }
}
