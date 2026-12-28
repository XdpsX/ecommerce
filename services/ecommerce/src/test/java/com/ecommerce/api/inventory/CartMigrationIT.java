package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.flyway.target=13")
class CartMigrationIT extends OrderFixture {
    @Test
    void preservesPopulatedHistory() throws Exception {
        UUID order = shipped(line(sku, 1));
        ok(send(cases(), "as", open(UUID.randomUUID(), order, true)));
        var before = shopHistory();
        Flyway.configure().target("14").dataSource(jdbc.getDataSource()).load().migrate();
        assertThat(shopHistory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer_carts", Integer.class))
                .isZero();
    }
}
