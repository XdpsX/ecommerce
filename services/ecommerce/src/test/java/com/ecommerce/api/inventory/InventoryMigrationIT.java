package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
public class InventoryMigrationIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Test
    void populatedCatalogSurvivesUpgradeWithoutBackfillAndHistoryCannotBeRewritten() {
        var source = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Flyway.configure()
                .dataSource(source)
                .target(MigrationVersion.fromVersion("9"))
                .load()
                .migrate();
        var jdbc = new JdbcTemplate(source);
        UUID owner = UUID.randomUUID();
        UUID shop = shop(jdbc, owner);
        UUID other = shop(jdbc, owner);
        UUID sku = sku(jdbc, shop, owner, "OLD", "Original");
        UUID product = jdbc.queryForObject("SELECT product_id FROM skus WHERE id=?", UUID.class, sku);
        UUID entry = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO product_gallery_entries(id,product_id,media_id,position,url,thumbnail_url,preview_url)
                VALUES (?,?,?,0,'https://image','https://thumbnail','https://preview')
                """, entry, product, UUID.randomUUID());
        jdbc.update("UPDATE skus SET image_gallery_entry_id=? WHERE id=?", entry, sku);
        jdbc.update("UPDATE products SET publication_status='PUBLISHED', version=7 WHERE id=?", product);

        Flyway.configure()
                .dataSource(source)
                .target(MigrationVersion.fromVersion("10"))
                .load()
                .migrate();
        UUID added = sku(jdbc, shop, owner, "NEW", "Second");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM products p JOIN skus s ON p.id=s.product_id
                JOIN product_gallery_entries g ON g.id=s.image_gallery_entry_id AND g.product_id=p.id
                WHERE p.id=? AND s.id=? AND s.shop_id=? AND g.id=? AND s.base_price=123
                    AND p.version=7 AND p.publication_status='PUBLISHED'
                """, Integer.class, product, sku, shop, entry))
                .isOne();
        assertThat(jdbc.queryForList("""
                SELECT s.id FROM skus s LEFT JOIN inventory_balances b ON b.sku_id=s.id
                WHERE b.sku_id IS NULL AND coalesce(b.on_hand,0)=0 AND coalesce(b.version,0)=0
                """, UUID.class)).containsExactlyInAnyOrder(sku, added);
        String balance = """
                INSERT INTO inventory_balances(shop_id,sku_id,on_hand,version,updated_at,updated_by)
                VALUES (?,?,1,1,now(),?)
                """;
        assertThatThrownBy(() -> jdbc.update(balance, other, sku, owner)).isInstanceOf(DataAccessException.class);
        jdbc.update(balance, shop, sku, owner);
        String receipt = """
                INSERT INTO inventory_adjustments(shop_id,id,sku_id,delta,reason,quantity_before,quantity_after,
                    version_after,created_at,created_by) VALUES (?,gen_random_uuid(),?,1,'RESTOCK',0,1,1,now(),?)
                """;
        assertThatThrownBy(() -> jdbc.update(receipt, other, sku, owner)).isInstanceOf(DataAccessException.class);
        jdbc.update(receipt, shop, sku, owner);
        jdbc.update("""
                INSERT INTO inventory_balances(shop_id,sku_id,on_hand,version,updated_at,updated_by)
                VALUES (?,?,0,1,now(),?)
                """, shop, added, owner);
        jdbc.update("""
                INSERT INTO inventory_adjustments(shop_id,id,sku_id,delta,reason,quantity_before,quantity_after,
                    version_after,created_at,created_by) VALUES (?,gen_random_uuid(),?,0,'CORRECTION',0,0,1,now(),?)
                """, shop, added, owner);
        var receipts = jdbc.queryForList("SELECT * FROM inventory_adjustments ORDER BY id");
        var balances = jdbc.queryForList("SELECT * FROM inventory_balances ORDER BY sku_id");
        UUID uncounted = sku(jdbc, shop, owner, "UNCOUNTED", "Third");
        Flyway.configure().dataSource(source).load().migrate();
        assertThat(jdbc.queryForList("SELECT * FROM inventory_adjustments ORDER BY id"))
                .isEqualTo(receipts);
        assertThat(jdbc.queryForList("""
                SELECT sku_id,shop_id,on_hand,version,updated_at,updated_by FROM inventory_balances
                WHERE reserved=0 ORDER BY sku_id
                """)).isEqualTo(balances);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM skus s LEFT JOIN inventory_balances b ON b.sku_id=s.id
                WHERE s.id=? AND b.sku_id IS NULL
                """, Integer.class, uncounted)).isOne();
        for (String sql : List.of(
                "UPDATE inventory_balances SET reserved=-1",
                "UPDATE inventory_balances SET reserved=on_hand+1",
                "UPDATE inventory_adjustments SET note='replacement'",
                "DELETE FROM inventory_adjustments",
                "DELETE FROM inventory_balances",
                "UPDATE skus SET code='CHANGED' WHERE code='NEW'",
                "DELETE FROM skus WHERE code='NEW'")) {
            assertThatThrownBy(() -> jdbc.update(sql)).as(sql).isInstanceOf(DataAccessException.class);
        }
    }

    @Test
    void refusesToMigrateDiscontinuousPhysicalHistory() {
        var admin = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        new JdbcTemplate(admin).execute("CREATE DATABASE invalid_history");
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/invalid_history"),
                postgres.getUsername(),
                postgres.getPassword());
        Flyway.configure()
                .dataSource(source)
                .target(MigrationVersion.fromVersion("10"))
                .load()
                .migrate();
        var jdbc = new JdbcTemplate(source);
        var owner = UUID.randomUUID();
        var shop = shop(jdbc, owner);
        var sku = sku(jdbc, shop, owner, "OLD", "Existing");
        jdbc.update("""
                INSERT INTO inventory_balances(shop_id,sku_id,on_hand,version,updated_at,updated_by)
                VALUES (?,?,3,2,now(),?)
                """, shop, sku, owner);
        jdbc.update("""
                INSERT INTO inventory_adjustments(shop_id,id,sku_id,delta,reason,quantity_before,quantity_after,
                    version_after,created_at,created_by) VALUES (?,gen_random_uuid(),?,1,'RESTOCK',0,1,1,now(),?)
                """, shop, sku, owner);
        // A valid final balance cannot conceal a broken chain of P4 receipts.
        jdbc.update("""
                INSERT INTO inventory_adjustments(shop_id,id,sku_id,delta,reason,quantity_before,quantity_after,
                    version_after,created_at,created_by) VALUES (?,gen_random_uuid(),?,1,'RESTOCK',2,3,2,now(),?)
                """, shop, sku, owner);
        assertThatThrownBy(() -> Flyway.configure().dataSource(source).load().migrate())
                .hasStackTraceContaining("Inventory balances and adjustment history disagree");
    }

    public static UUID shop(JdbcTemplate jdbc, UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shops(id,owner_id,name,slug,created_at,created_by,updated_at,updated_by)
                VALUES (?,?,'Shop',?,now(),?,now(),?)
                """, id, owner, "shop-" + id, owner, owner);
        return id;
    }

    public static UUID sku(JdbcTemplate jdbc, UUID shop, UUID owner, String code, String name) {
        UUID category = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID sku = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO categories(id,name,slug,status,visibility,display_order,version,created_at,created_by,updated_at,updated_by)
                VALUES (?,?,?,'ACTIVE','PRIVATE',(SELECT count(*) FROM categories),0,now(),?,now(),?)
                """, category, "Category " + category, "category-" + category, owner, owner);
        jdbc.update("""
                INSERT INTO products(id,shop_id,category_id,name,slug,version,created_at,created_by,updated_at,updated_by)
                VALUES (?,?,?,?,?,0,now(),?,now(),?)
                """, product, shop, category, name, "product-" + product, owner, owner);
        jdbc.update("""
                INSERT INTO skus(id,shop_id,product_id,code,combination_key,status,base_price,created_at,created_by,updated_at,updated_by)
                VALUES (?,?,?,?,'','ACTIVE',123,now(),?,now(),?)
                """, sku, shop, product, code, owner, owner);
        return sku;
    }
}
