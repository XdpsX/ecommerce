package com.ecommerce.api.cart;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.inventory.InventoryMigrationIT;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
@Testcontainers
abstract class CartFixture {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CartService carts;

    @Autowired
    MockMvc mvc;

    final UUID customer = UUID.randomUUID();
    final UUID owner = UUID.randomUUID();
    UUID shop, sku, product;

    @BeforeEach
    void setup() {
        shop = shop();
        sku = stock(shop, "ONE");
        product = product(sku);
    }

    UUID shop() {
        UUID id = InventoryMigrationIT.shop(jdbc, owner);
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' WHERE id=?", id);
        return id;
    }

    UUID stock(UUID shopId, String code) {
        UUID id = InventoryMigrationIT.sku(jdbc, shopId, owner, code, "Product " + code);
        jdbc.update("UPDATE products SET publication_status='PUBLISHED' WHERE id=?", product(id));
        jdbc.update(
                "INSERT INTO inventory_balances(shop_id,sku_id,on_hand,reserved,version,updated_at,updated_by) VALUES (?,?,7,2,1,now(),?)",
                shopId,
                id,
                owner);
        return id;
    }

    UUID product(UUID id) {
        return jdbc.queryForObject("SELECT product_id FROM skus WHERE id=?", UUID.class, id);
    }

    CartInput input(long version, UUID importId, int quantity) {
        return new CartInput(version, importId, Map.of(sku, new CartInput.Line(product, sku, quantity)));
    }
}
