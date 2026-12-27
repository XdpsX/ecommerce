package com.ecommerce.api.inventory;

import static com.ecommerce.api.inventory.InventoryMigrationIT.shop;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.product.repository.SaleCatalog;

class OrderManagementIT extends OrderFixture {
    @Test
    void pricesAtInclusiveStartAndExclusiveEnd(
            @Autowired SaleCatalog catalog, @Autowired TransactionTemplate transactions) {
        transactions.executeWithoutResult(tx -> {
            jdbc.update("""
                UPDATE skus SET sale_price=10,sale_starts_at='2026-01-01T00:00:00Z',sale_ends_at='2026-02-01T00:00:00Z'
                WHERE id=?
                """, sku);
            var ids = List.of(sku);
            assertThat(catalog.lockProducts(shop, ids)).isTrue();
            assertThat(catalog.snapshots(shop, ids, Instant.parse("2026-01-01T00:00:00Z"))
                            .get(sku)
                            .unitPrice())
                    .isEqualByComparingTo("10");
            assertThat(catalog.snapshots(shop, ids, Instant.parse("2026-02-01T00:00:00Z"))
                            .get(sku)
                            .unitPrice())
                    .isEqualByComparingTo("123");
        });
    }

    @Test
    void normalizesNamesAndRejectsClientMoneyOverrides() throws Exception {
        String body = place(command, line(sku, 1));
        write("", body.replace("\"lines\"", "\"currency\":\"VND\",\"lines\"")).andExpect(status().isBadRequest());
        write("", body.replace("Sample %", "😀".repeat(101))).andExpect(status().isBadRequest());
        String canonical = body.replace("Sample %", "ế".repeat(100));
        String original = ok(write("", body.replace("Sample %", "e\u0302\u0301".repeat(100))));
        assertThat(ok(write("", canonical))).isEqualTo(original);
    }

    @Test
    void zeroPriceAndCanonicalReplayPreserveExactlyOneReservation() throws Exception {
        jdbc.update("UPDATE skus SET base_price=0 WHERE id=?", sku);
        String body = place(command, line(sku, 1).replace("\"123\"", "\"0\""));
        var result = race("", body, "", body.replace("  Sample %  ", "Sample %"));
        assertThat(ok(result.getFirst())).isEqualTo(ok(result.getLast()));
        read(root + "/" + command).andExpect(jsonPath("$.total").value("0"));
        assertThat(jdbc.queryForObject("SELECT reserved FROM inventory_balances", Integer.class))
                .isOne();
        String cancel = action(0, ",\"reason\":\" rescheduled \"");
        var saved = ok(write("/" + command + "/cancel", cancel));
        assertThat(ok(write("/" + command + "/cancel", cancel))).isEqualTo(saved);
        error(
                write("/" + command + "/cancel", cancel.replace("rescheduled", "changed")),
                409,
                "ORDER_COMMAND_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT reserved FROM inventory_balances", Integer.class))
                .isZero();
    }

    @Test
    void invalidFiltersAndUnknownReceiptsAreScoped() throws Exception {
        for (String query : List.of(
                "page=-1",
                "size=101",
                "sort=phone",
                "direction=sideways",
                "status=BAD",
                "createdFrom=2026-12-27T00:00:00Z&createdBefore=2026-12-26T00:00:00Z")) {
            read(root + "?" + query).andExpect(status().isBadRequest());
        }
        error(read(root + "/" + command + "/commands/" + command), 404, "ORDER_COMMAND_NOT_FOUND");
    }

    @Test
    void immutableCodLifecycleAndHistoricalReplay() throws Exception {
        var other = stock("TWO", 4);
        var a = line(sku, 3);
        var b = line(other, 2);
        String order = "/" + command;
        String original = ok(write("", place(command, a, b)));
        jdbc.update("UPDATE shops SET visibility='PRIVATE' WHERE id=?", shop);
        jdbc.update("UPDATE skus SET base_price=456,status='INACTIVE' WHERE shop_id=?", shop);
        jdbc.update("UPDATE products SET name='Changed' WHERE shop_id=?", shop);
        var confirm = action(0, "");
        String confirmed = ok(write(order + "/confirm", confirm));
        error(write(order + "/ship", action(0, ",\"handoverConfirmed\":true")), 409, "ORDER_VERSION_CONFLICT");
        write(order + "/ship", action(1, ",\"handoverConfirmed\":false")).andExpect(status().isBadRequest());
        ok(write(order + "/ship", action(1, ",\"handoverConfirmed\":true,\"tracking\":\" track \"")));
        error(write(order + "/cancel", action(2, ",\"reason\":\"late\"")), 409, "ORDER_TRANSITION_INVALID");
        write(order + "/deliver", action(2, "")).andExpect(status().isBadRequest());
        write(order + "/deliver", action(2, ",\"deliveryAndCollectionConfirmed\":true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("COLLECTED"));
        assertThat(ok(write("", place(command, b, a)))).isEqualTo(original);
        assertThat(ok(write(order + "/confirm", confirm))).isEqualTo(confirmed);
        assertThat(ok(read(root + order + "/commands/" + command))).isEqualTo(original);
        error(write("", place(command, a)), 409, "ORDER_COMMAND_CONFLICT");
        read(root + order)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value("615"))
                .andExpect(jsonPath("$.timeline.length()").value(4))
                .andExpect(jsonPath("$.lines[0].unitPrice").value("123"))
                .andExpect(jsonPath("$.lines[0].productName").value(startsWith("Product ")))
                .andExpect(jsonPath("$.version").value(3));
        mvc.perform(get(root + "?status=DELIVERED&paymentStatus=COLLECTED&sort=total&direction=asc")
                        .param("q", "%")
                        .header("Authorization", "Bearer read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].phone").doesNotExist())
                .andExpect(jsonPath("$.content[0].address").doesNotExist());
        read(root + "?size=1&page=3")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content").isEmpty());
        assertThat(jdbc.queryForObject("SELECT sum(on_hand) FROM inventory_balances", Integer.class))
                .isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT sum(reserved) FROM inventory_balances", Integer.class))
                .isZero();
    }

    @Test
    void rejectsInactiveIncompatibleAndForeignSkusAndCountsZeroAsVerified() throws Exception {
        var another = shop(jdbc, owner);
        var foreign = InventoryMigrationIT.sku(jdbc, another, owner, "FOREIGN", "Foreign product");
        error(write("", place(command, line(foreign, 1))), 404, "ORDER_SKU_NOT_FOUND");
        var zero = stock("ZERO", 0);
        ok(send("/api/shops/" + shop + "/inventory/" + zero + "/adjustments", "stock", """
                {"adjustmentId":"%s","reason":"CORRECTION","delta":0,"expectedVersion":0}
                """.formatted(
                        UUID.randomUUID())));
        error(write("", place(command, line(zero, 1))), 409, "ORDER_INSUFFICIENT_STOCK");
        jdbc.update("UPDATE skus SET status='INACTIVE' WHERE id=?", sku);
        error(write("", place(command, line(sku, 1))), 409, "ORDER_NOT_SELLABLE");
        jdbc.update("UPDATE skus SET status='ACTIVE' WHERE id=?", sku);
        var option = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO variant_options(id,code,name,status,created_at,created_by,updated_at,updated_by)
                VALUES (?,'shade','Shade','ACTIVE',now(),?,now(),?)
                """, option, owner, owner);
        jdbc.update("INSERT INTO product_options SELECT product_id,?,0 FROM skus WHERE id=?", option, sku);
        error(write("", place(command, line(sku, 1))), 409, "ORDER_NOT_SELLABLE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class))
                .isZero();
    }

    @Test
    void failedShipmentCommitRollsBackBothLinesAndAllowsIdenticalRetry() throws Exception {
        var other = stock("TWO", 4);
        var path = "/" + command;
        ok(write("", place(command, line(sku, 2), line(other, 3))));
        var confirm = action(0, "");
        ok(write(path + "/confirm", confirm));
        error(
                write(path + "/cancel", confirm.replace("}", ",\"reason\":\"changed action\"}")),
                409,
                "ORDER_COMMAND_CONFLICT");
        var ship = action(1, ",\"handoverConfirmed\":true");
        jdbc.execute("""
            CREATE FUNCTION pause_order_commit() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN RAISE EXCEPTION 'test failure'; END $$;
            CREATE CONSTRAINT TRIGGER fail_ship AFTER INSERT ON order_commands
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pause_order_commit()
            """);
        write(path + "/ship", ship).andExpect(status().isInternalServerError());
        read(root + path)
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM inventory_order_allocations WHERE state='RESERVED'", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT sum(on_hand) FROM inventory_balances", Integer.class))
                .isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_order_events", Integer.class))
                .isEqualTo(2);
        jdbc.execute("DROP FUNCTION pause_order_commit() CASCADE");
        ok(write(path + "/ship", ship));
        assertThat(jdbc.queryForObject("SELECT sum(on_hand) FROM inventory_balances", Integer.class))
                .isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT max(version) FROM products", Integer.class))
                .isZero();
    }

    @Test
    void rejectsInvalidOrForeignLinesWithoutPartialWrites() throws Exception {
        var empty = stock("EMPTY", 0);
        var a = line(sku, 2);
        for (String body : List.of(
                place(command, a, a),
                place(command, line(sku, 1000)),
                place(command, a.replace(":2,", ":2.1,")),
                place(command, a).replace("0123", "x\\ny"))) {
            write("", body).andExpect(status().isBadRequest());
        }
        error(write("", place(command, a, line(empty, 1))), 409, "ORDER_OPENING_STOCK_UNVERIFIED");
        error(write("", place(command, a.replace("\"123\"", "\"456\""))), 409, "ORDER_PRICE_CHANGED");
        error(write("", place(command, a, line(UUID.randomUUID(), 1))), 404, "ORDER_SKU_NOT_FOUND");
        error(write("", place(command, line(sku, 6))), 409, "ORDER_INSUFFICIENT_STOCK");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT reserved FROM inventory_balances", Integer.class))
                .isZero();
        var body = place(command, a);
        send(root, "write", body).andExpect(status().isForbidden());
        send(root, "foreign", body).andExpect(status().isNotFound());
        ok(write("", body));
        send(root, "foreign", body).andExpect(status().isNotFound());
        send(root + "/" + command + "/confirm", "create", action(0, "")).andExpect(status().isForbidden());
        for (String token : List.of("create", "write", "stock"))
            mvc.perform(get(root).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        read(root.replace(shop.toString(), shop(jdbc, owner).toString()) + "/" + command)
                .andExpect(status().isNotFound());
    }

    @Test
    void reversedOrdersCompeteForLastUnitsAndShipExcludesCancellation() throws Exception {
        var other = stock("TWO", 4);
        var a = line(sku, 5);
        var b = line(other, 4);
        var first = place(command, a, b);
        var results = race("", first, "", place(UUID.randomUUID(), b, a));
        ok(results.getFirst());
        error(results.getLast(), 409, "ORDER_INSUFFICIENT_STOCK");
        var path = "/" + command;
        String confirm = action(0, "");
        results = race(path + "/confirm", confirm, path + "/confirm", confirm);
        assertThat(ok(results.getFirst())).isEqualTo(ok(results.getLast()));
        results = race(
                path + "/ship",
                action(1, ",\"handoverConfirmed\":true"),
                path + "/cancel",
                action(1, ",\"reason\":\"stop\""));
        ok(results.getFirst());
        error(results.getLast(), 409, "ORDER_VERSION_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT sum(on_hand+reserved) FROM inventory_balances", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_order_events", Integer.class))
                .isEqualTo(4);
    }

    @Test
    void concurrentDisjointLinesCannotReuseOneIdentity() throws Exception {
        var other = stock("TWO", 4);
        var results = race("", place(command, line(sku, 1)), "", place(command, line(other, 2)));
        ok(results.getFirst());
        error(results.getLast(), 409, "ORDER_COMMAND_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT reserved FROM inventory_balances WHERE sku_id=?", Integer.class, other))
                .isZero();
    }

    private List<ResultActions> race(String firstPath, String firstBody, String secondPath, String secondBody)
            throws Exception {
        jdbc.execute("""
            CREATE OR REPLACE FUNCTION pause_order_commit() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN PERFORM pg_advisory_xact_lock(526); RETURN NULL; END $$;
            DROP TRIGGER IF EXISTS pause_commit ON order_commands;
            CREATE CONSTRAINT TRIGGER pause_commit AFTER INSERT ON order_commands
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pause_order_commit()
            """);
        try (var workers = Executors.newFixedThreadPool(2);
                var gate = jdbc.getDataSource().getConnection();
                var statement = gate.createStatement()) {
            gate.setAutoCommit(false);
            try (var lock = statement.executeQuery("SELECT pg_backend_pid(), pg_advisory_xact_lock(526)")) {
                lock.next();
                int blocker = lock.getInt(1);
                var first = workers.submit(() -> write(firstPath, firstBody));
                int writer = awaitBlockedBy(blocker);
                var second = workers.submit(() -> write(secondPath, secondBody));
                awaitBlockedBy(writer);
                gate.commit();
                return List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
            } finally {
                gate.rollback();
            }
        }
    }

    private int awaitBlockedBy(int blocker) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1700);
        while (System.nanoTime() < deadline) {
            var waiting = jdbc.queryForList("""
                    SELECT pid FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))

                    """, Integer.class, blocker);
            if (!waiting.isEmpty()) return waiting.getFirst();
            Thread.sleep(10);
        }
        throw new AssertionError("No Order writer reached blocker " + blocker);
    }
}
