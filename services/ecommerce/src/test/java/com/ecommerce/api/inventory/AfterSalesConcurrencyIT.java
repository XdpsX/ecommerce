package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AfterSalesConcurrencyIT extends OrderFixture {
    @Test
    void deliveryAndReturnOpeningHaveOneSerialWinner() throws Exception {
        var order = shipped(line(sku, 1));
        assertThat(race(
                        "orders",
                        () -> write("/" + order + "/deliver", delivery()),
                        () -> send(cases(), "as", open(UUID.randomUUID(), order, true))))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject(
                        "select (select count(*) from after_sales_cases)+(select count(*) from order_commands where action='DELIVER')",
                        Integer.class))
                .isOne();
    }

    private List<Integer> race(String table, Callable<ResultActions> first, Callable<ResultActions> second)
            throws Exception {
        try (var pool = Executors.newFixedThreadPool(2);
                var gate = jdbc.getDataSource().getConnection();
                var stmt = gate.createStatement()) {
            gate.setAutoCommit(false);
            stmt.execute("select * from " + table + " for update");
            var a = pool.submit(first);
            var b = pool.submit(second);
            try {
                long deadline = System.nanoTime() + 1_800_000_000L;
                int waiting;
                do {
                    waiting = jdbc.queryForObject(
                            "select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock' and cardinality(pg_blocking_pids(pid))>0",
                            Integer.class);
                    if (waiting < 2) Thread.sleep(10);
                } while (waiting < 2 && System.nanoTime() < deadline);
                assertThat(waiting).isGreaterThanOrEqualTo(2);
            } finally {
                gate.rollback();
            }
            return List.of(
                    a.get().andReturn().getResponse().getStatus(),
                    b.get().andReturn().getResponse().getStatus());
        }
    }

    @Test
    void cancelAndReceiveSerialize() throws Exception {
        var id = returned(true);
        String path = cases() + "/" + id;
        assertThat(race(
                        "orders",
                        () -> send(path + "/cancel", "as", action(0, ",\"reason\":\"withdraw\"")),
                        () -> send(path + "/receive", "as", receive(sku, 2, true))))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from after_sales_commands", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void saleAndReturnPreserveReserved() throws Exception {
        var id = returned(true);
        assertThat(race(
                        "inventory_balances",
                        () -> write("", place(UUID.randomUUID(), line(sku, 1))),
                        () -> send(cases() + "/" + id + "/receive", "as", receive(sku, 2, true))))
                .containsExactly(200, 200);
        assertThat(jdbc.queryForObject(
                        "select count(*) from inventory_balances where reserved=1 and on_hand=5 and version=5",
                        Integer.class))
                .isOne();
    }

    @Test
    void manualAdjustmentAndReturnFollowOneVersionChain() throws Exception {
        var id = returned(true);
        var codes = race(
                "inventory_balances",
                () -> send(
                        "/api/shops/" + shop + "/inventory/" + sku + "/adjustments",
                        "stock",
                        action(3, ",\"delta\":1,\"reason\":\"CORRECTION\"").replace("commandId", "adjustmentId")),
                () -> send(cases() + "/" + id + "/receive", "as", receive(sku, 2, true)));
        assertThat(codes.get(1)).isEqualTo(200);
        assertThat(codes.get(0)).isIn(200, 409);
        assertThat(jdbc.queryForObject("select on_hand from inventory_balances", Integer.class))
                .isEqualTo(codes.get(0) == 200 ? 6 : 5);
    }

    @Test
    void concurrentRefundRecordsOnce() throws Exception {
        var id = returned(false);
        String path = cases() + "/" + id;
        ok(send(path + "/receive", "as", receive(sku, 0, false)));
        String body = refund(UUID.randomUUID());
        assertThat(race("orders", () -> send(path + "/refund", "as", body), () -> send(path + "/refund", "as", body)))
                .containsExactly(200, 200);
        assertThat(jdbc.queryForObject(
                        "select count(*) from after_sales_commands where action='RECORD_REFUND'", Integer.class))
                .isOne();
    }

    @Test
    void cancelAndDeliveryRespectTheGate() throws Exception {
        var order = shipped(line(sku, 1));
        var id = UUID.randomUUID();
        ok(send(cases(), "as", open(id, order, true)));
        var result = race(
                "orders",
                () -> send(cases() + "/" + id + "/cancel", "as", action(0, ",\"reason\":\"withdrawn\"")),
                () -> write("/" + order + "/deliver", delivery()));
        assertThat(result.get(0)).isEqualTo(200);
        assertThat(result.get(1)).isIn(200, 409);
        assertThat(jdbc.queryForObject("select state from after_sales_cases", String.class))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from orders", String.class))
                .isEqualTo(result.get(1) == 200 ? "DELIVERED" : "SHIPPED");
    }

    @Test
    void concurrentDifferentOrderReuseOfOpeningIdHasOneWinner() throws Exception {
        var one = shipped(line(sku, 1));
        var two = shipped(line(sku, 1));
        var id = UUID.randomUUID();
        assertThat(race(
                        "orders",
                        () -> send(cases(), "as", open(id, one, true)),
                        () -> send(cases(), "as", open(id, two, true))))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from after_sales_cases", Integer.class))
                .isOne();
    }

    @Test
    void reverseSkuOrderReturnsAndReplayKeepMixedChainsContiguous() throws Exception {
        var second = stock("REVERSE", 5);
        var firstOrder = shipped(line(sku, 1), line(second, 1));
        var secondOrder = shipped(line(second, 1), line(sku, 1));
        var firstId = UUID.randomUUID();
        var secondId = UUID.randomUUID();
        ok(send(cases(), "as", open(firstId, firstOrder, true)));
        ok(send(cases(), "as", open(secondId, secondOrder, true)));
        String one = receive(sku, 1, true).replace("}]", "},{\"skuId\":\"" + second + "\",\"restockQuantity\":1}]");
        String two = receive(second, 1, true).replace("}]", "},{\"skuId\":\"" + sku + "\",\"restockQuantity\":1}]");
        assertThat(race(
                        "inventory_balances",
                        () -> send(cases() + "/" + firstId + "/receive", "as", one),
                        () -> send(cases() + "/" + secondId + "/receive", "as", two)))
                .containsExactly(200, 200);
        ok(send(
                cases() + "/" + firstId + "/receive",
                "as",
                one.replace(sku.toString(), "swap")
                        .replace(second.toString(), sku.toString())
                        .replace("swap", second.toString())));
        assertThat(jdbc.queryForObject("""
        WITH activity AS (
            SELECT sku_id,version_after,quantity_before,quantity_after FROM inventory_adjustments
            UNION ALL SELECT sku_id,version_after,quantity_before,quantity_after FROM inventory_order_events
            UNION ALL SELECT sku_id,version_after,quantity_before,quantity_after FROM inventory_return_events
        ), chain AS (
            SELECT *,row_number() OVER w AS position,lag(quantity_after,1,0) OVER w AS prior
            FROM activity WINDOW w AS (PARTITION BY sku_id ORDER BY version_after)
        )
        SELECT count(*) FROM chain WHERE version_after=position AND quantity_before=prior
        """, Integer.class)).isEqualTo(14);
        assertThat(jdbc.queryForObject(
                        "select count(*) from inventory_balances where version=7 and on_hand=5 and reserved=0",
                        Integer.class))
                .isEqualTo(2);
    }
}
