package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.stream.Stream;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.flyway.target=13")
class CartMigrationIT extends OrderFixture {
    @Test
    void preservesPopulatedHistory() throws Exception {
        UUID order = shipped(line(sku, 1));
        ok(send(cases(), "as", open(UUID.randomUUID(), order, true)));
        var before = history();
        Flyway.configure().dataSource(jdbc.getDataSource()).load().migrate();
        assertThat(history()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer_carts", Integer.class))
                .isZero();
    }

    private java.util.List<String> history() {
        return Stream.of(
                        "shops",
                        "categories",
                        "products",
                        "skus",
                        "orders",
                        "order_lines",
                        "order_commands",
                        "inventory_order_allocations",
                        "inventory_balances",
                        "inventory_order_events",
                        "inventory_adjustments",
                        "after_sales_cases",
                        "after_sales_commands",
                        "after_sales_inspections",
                        "inventory_return_events")
                .map(table -> jdbc.queryForObject(
                        "select jsonb_agg(to_jsonb(t) order by to_jsonb(t))::text from " + table + " t", String.class))
                .toList();
    }
}
