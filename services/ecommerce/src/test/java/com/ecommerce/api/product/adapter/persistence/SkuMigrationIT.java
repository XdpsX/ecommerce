package com.ecommerce.api.product.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class SkuMigrationIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Test
    void upgradesPopulatedV7AndEnforcesShopIdentityHistorySelectionsAndExactPrices() {
        String schema = "sku_migration_it";
        Flyway v7 = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("7"))
                .load();
        v7.migrate();
        var dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl() + "&currentSchema=" + schema, postgres.getUsername(), postgres.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        UUID actor = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID shop = UUID.randomUUID();
        UUID otherShop = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID otherProduct = UUID.randomUUID();
        UUID sameShopProduct = UUID.randomUUID();
        UUID option = UUID.randomUUID();
        UUID value = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-24T12:00:00Z");
        insertCategory(jdbc, category, actor, now);
        insertShop(jdbc, shop, actor, now);
        insertShop(jdbc, otherShop, actor, now);
        insertProduct(jdbc, product, shop, category, actor, now);
        insertProduct(jdbc, otherProduct, otherShop, category, actor, now);
        insertProduct(jdbc, sameShopProduct, shop, category, actor, now);
        jdbc.update(
                "INSERT INTO variant_options(id, code, name, status, version, created_at, created_by, updated_at, updated_by) VALUES (?, 'color', 'Color', 'ACTIVE', 0, ?, ?, ?, ?)",
                option,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
        jdbc.update(
                "INSERT INTO variant_option_values(id, option_id, code, name, status, position, created_at, created_by, updated_at, updated_by) VALUES (?, ?, 'red', 'Red', 'ACTIVE', 0, ?, ?, ?, ?)",
                value,
                option,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);

        Flyway latest = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .load();
        latest.migrate();

        assertThat(jdbc.queryForObject("SELECT name FROM products WHERE id = ?", String.class, product))
                .isEqualTo("Persisted Product");
        assertThat(jdbc.queryForObject("SELECT code FROM variant_option_values WHERE id = ?", String.class, value))
                .isEqualTo("red");

        UUID simple = UUID.randomUUID();
        insertSku(jdbc, simple, shop, product, "SKU-1", "", actor, now);
        assertThatThrownBy(() -> insertSku(jdbc, UUID.randomUUID(), shop, product, "SKU-2", "", actor, now))
                .isInstanceOf(RuntimeException.class);
        insertSku(jdbc, UUID.randomUUID(), otherShop, otherProduct, "SKU-1", "", actor, now);
        assertThatThrownBy(() -> insertSku(
                        jdbc, UUID.randomUUID(), shop, sameShopProduct, "SKU-1", "other-combination", actor, now))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> insertSku(jdbc, UUID.randomUUID(), shop, otherProduct, "SKU-3", "", actor, now))
                .isInstanceOf(RuntimeException.class);

        String key = option + "=" + value;
        UUID variable = UUID.randomUUID();
        new TransactionTemplate(new DataSourceTransactionManager(dataSource)).executeWithoutResult(status -> {
            insertSku(jdbc, variable, shop, product, "SKU-4", key, actor, now);
            jdbc.update(
                    "INSERT INTO sku_option_values(sku_id, option_id, value_id) VALUES (?, ?, ?)",
                    variable,
                    option,
                    value);
        });
        assertThat(jdbc.queryForObject("SELECT combination_key FROM skus WHERE id = ?", String.class, variable))
                .isEqualTo(key);
        assertThatThrownBy(() -> new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                        .executeWithoutResult(status ->
                                insertSku(jdbc, UUID.randomUUID(), shop, product, "SKU-5", "bad-key", actor, now)))
                .isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM skus WHERE id = ?", simple))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE skus SET code = 'CHANGED' WHERE id = ?", simple))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE sku_option_values SET value_id = ? WHERE sku_id = ?", UUID.randomUUID(), variable))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE skus SET base_price = 1.5 WHERE id = ?", simple))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE skus SET base_price = 1000000000000 WHERE id = ?", simple))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE skus SET status = 'ACTIVE' WHERE id = ?", simple))
                .isInstanceOf(RuntimeException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM skus WHERE shop_id = ?", Integer.class, shop))
                .isEqualTo(2);
    }

    private static void insertCategory(JdbcTemplate jdbc, UUID id, UUID actor, Instant now) {
        jdbc.update(
                "INSERT INTO categories(id, name, slug, status, visibility, display_order, version, created_at, created_by, updated_at, updated_by) VALUES (?, 'Existing category', 'existing-category', 'ACTIVE', 'PRIVATE', 0, 0, ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }

    private static void insertShop(JdbcTemplate jdbc, UUID id, UUID actor, Instant now) {
        jdbc.update(
                "INSERT INTO shops(id, owner_id, name, slug, created_at, created_by, updated_at, updated_by) VALUES (?, ?, 'Existing Shop', ?, ?, ?, ?, ?)",
                id,
                actor,
                "shop-" + id,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }

    private static void insertProduct(JdbcTemplate jdbc, UUID id, UUID shop, UUID category, UUID actor, Instant now) {
        jdbc.update(
                "INSERT INTO products(id, shop_id, category_id, name, slug, created_at, created_by, updated_at, updated_by) VALUES (?, ?, ?, 'Persisted Product', ?, ?, ?, ?, ?)",
                id,
                shop,
                category,
                "product-" + id,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }

    private static void insertSku(
            JdbcTemplate jdbc,
            UUID id,
            UUID shop,
            UUID product,
            String code,
            String combination,
            UUID actor,
            Instant now) {
        jdbc.update(
                "INSERT INTO skus(id, shop_id, product_id, code, combination_key, status, created_at, created_by, updated_at, updated_by) VALUES (?, ?, ?, ?, ?, 'INACTIVE', ?, ?, ?, ?)",
                id,
                shop,
                product,
                code,
                combination,
                Timestamp.from(now),
                actor,
                Timestamp.from(now),
                actor);
    }
}
