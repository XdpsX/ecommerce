package com.ecommerce.api.product.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
class ProductGalleryMigrationIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Test
    void upgradesPopulatedV8PreservingDataAndEnforcesGalleryAndCompositeSkuConstraints() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("8"))
                .load()
                .migrate();
        var datasource =
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(datasource);
        UUID actor = UUID.randomUUID();
        UUID shop = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID sku = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shops(id,owner_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,'Shop','shop',now(),?,now(),?)",
                shop,
                actor,
                actor,
                actor);
        jdbc.update(
                "INSERT INTO categories(id,name,slug,status,visibility,display_order,version,created_at,created_by,updated_at,updated_by) VALUES (?,'Category','category','ACTIVE','PRIVATE',0,0,now(),?,now(),?)",
                category,
                actor,
                actor);
        for (UUID id : java.util.List.of(product, other)) {
            jdbc.update(
                    "INSERT INTO products(id,shop_id,category_id,name,slug,version,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'Product',?,7,now(),?,now(),?)",
                    id,
                    shop,
                    category,
                    "product-" + id,
                    actor,
                    actor);
        }
        jdbc.update(
                "INSERT INTO skus(id,shop_id,product_id,code,combination_key,status,base_price,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'SKU','', 'ACTIVE',123,now(),?,now(),?)",
                sku,
                shop,
                product,
                actor,
                actor);
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
        assertThat(jdbc.queryForObject("SELECT version FROM products WHERE id = ?", Long.class, product))
                .isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT publication_status FROM products WHERE id = ?", String.class, product))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("SELECT base_price FROM skus WHERE id = ?", Long.class, sku))
                .isEqualTo(123);
        assertThat(jdbc.queryForObject("SELECT image_gallery_entry_id FROM skus WHERE id = ?", UUID.class, sku))
                .isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM product_gallery_entries", Integer.class))
                .isZero();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        insert(jdbc, first, product, UUID.randomUUID(), 0);
        insert(jdbc, second, product, UUID.randomUUID(), 1);
        var transaction = new TransactionTemplate(new DataSourceTransactionManager(datasource));
        transaction.executeWithoutResult(status -> {
            jdbc.update("UPDATE product_gallery_entries SET position = 1 WHERE id = ?", first);
            jdbc.update("UPDATE product_gallery_entries SET position = 0 WHERE id = ?", second);
        });
        assertThatThrownBy(() -> insert(jdbc, UUID.randomUUID(), product, UUID.randomUUID(), 0))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE product_gallery_entries SET product_id = ? WHERE id = ?", other, first))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE product_gallery_entries SET id = ? WHERE id = ?", UUID.randomUUID(), first))
                .isInstanceOf(RuntimeException.class);
        UUID foreign = UUID.randomUUID();
        UUID media = UUID.randomUUID();
        insert(jdbc, foreign, other, media, 0);
        assertThatThrownBy(() -> jdbc.update("UPDATE skus SET image_gallery_entry_id = ? WHERE id = ?", foreign, sku))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> insert(jdbc, UUID.randomUUID(), product, media, 2))
                .isInstanceOf(RuntimeException.class);
        jdbc.update("UPDATE skus SET image_gallery_entry_id = ? WHERE id = ?", first, sku);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM product_gallery_entries WHERE id = ?", first))
                .isInstanceOf(RuntimeException.class);
        for (int i = 2; i < 10; i++) insert(jdbc, UUID.randomUUID(), product, UUID.randomUUID(), i);
        assertThatThrownBy(() -> insert(jdbc, UUID.randomUUID(), product, UUID.randomUUID(), 10))
                .isInstanceOf(RuntimeException.class);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM product_gallery_entries WHERE product_id = ?", Integer.class, product))
                .isEqualTo(10);
        jdbc.update("UPDATE products SET publication_status = 'PUBLISHED' WHERE id = ?", product);
        jdbc.update("UPDATE products SET publication_status = 'ARCHIVED' WHERE id = ?", product);
        assertThatThrownBy(() -> jdbc.update("UPDATE products SET publication_status = 'OTHER' WHERE id = ?", product))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM skus WHERE id = ?", sku))
                .isInstanceOf(RuntimeException.class);
    }

    private static void insert(JdbcTemplate jdbc, UUID id, UUID product, UUID media, int position) {
        jdbc.update(
                "INSERT INTO product_gallery_entries(id,product_id,media_id,position,url,thumbnail_url,preview_url) VALUES (?,?,?,?, 'https://image','https://thumbnail','https://preview')",
                id,
                product,
                media,
                position);
    }
}
