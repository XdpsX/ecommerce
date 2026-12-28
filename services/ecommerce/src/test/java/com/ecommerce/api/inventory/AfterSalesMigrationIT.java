package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.flyway.target=12")
class AfterSalesMigrationIT extends OrderFixture {
    @Test
    void preservesP5HistoryAndReservations() throws Exception {
        var order = shipped(line(sku, 1));
        // V12 has no case table. Seed the original P5 transition before installing the new gate.
        jdbc.update("""
WITH delivered AS (UPDATE orders SET status='DELIVERED',payment_status='COLLECTED',version=3,updated_at=now()
WHERE id=? RETURNING *)
INSERT INTO order_commands(shop_id,order_id,command_id,action,expected_version,resulting_version,from_status,from_payment_status,status,payment_status,actor_id,created_at)
SELECT shop_id,id,gen_random_uuid(),'DELIVER',2,3,'SHIPPED','UNCOLLECTED',status,payment_status,updated_by,updated_at FROM delivered
""", order);
        shipped(line(sku, 1));
        for (String action : new String[] {"confirm", "cancel", "place"}) {
            var id = UUID.randomUUID();
            ok(write("", place(id, line(sku, 1))));
            if (!action.equals("place"))
                ok(write("/" + id + "/" + action, action(0, action.equals("cancel") ? ",\"reason\":\"test\"" : "")));
        }
        var zero = stock("ZERO", 1);
        ok(send(
                "/api/shops/" + shop + "/inventory/" + zero + "/adjustments",
                "stock",
                action(1, ",\"reason\":\"CORRECTION\",\"delta\":-1").replace("commandId", "adjustmentId")));
        var before = history();
        Flyway.configure().target("13").dataSource(jdbc.getDataSource()).load().migrate();
        assertThat(history()).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from after_sales_cases", Integer.class))
                .isZero();
    }

    private String history() {
        return java.util.stream.Stream.of(
                        "orders",
                        "order_lines",
                        "order_commands",
                        "inventory_order_allocations",
                        "inventory_balances",
                        "inventory_order_events",
                        "inventory_adjustments")
                .map(table -> jdbc.queryForObject(
                        "select jsonb_agg(to_jsonb(t) order by to_jsonb(t))::text from " + table + " t", String.class))
                .collect(java.util.stream.Collectors.joining());
    }
}
