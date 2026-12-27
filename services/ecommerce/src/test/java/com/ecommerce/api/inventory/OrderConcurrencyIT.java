package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.jooq.DSLContext;
import org.jooq.ExecuteListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OrderConcurrencyIT extends OrderFixture {
    @Autowired
    DSLContext dsl;

    @Autowired
    PlatformTransactionManager transactions;

    @ParameterizedTest
    @ValueSource(
            strings = {"UPDATE shops SET visibility='PRIVATE'", "UPDATE products SET publication_status='ARCHIVED'"})
    void placementWaitsForEligibilityWriterAndReadsItsCommittedState(String change) throws Exception {
        try (var pool = Executors.newSingleThreadExecutor();
                var gate = jdbc.getDataSource().getConnection();
                var statement = gate.createStatement()) {
            gate.setAutoCommit(false);
            statement.executeUpdate(change);
            try (var pid = statement.executeQuery("SELECT pg_backend_pid()")) {
                pid.next();
                int blocker = pid.getInt(1);
                var placement = pool.submit(() -> write("", place(command, line(sku, 1))));
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1700);
                while (!jdbc.queryForObject("""
                        SELECT EXISTS (SELECT FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid)))
                        """, Boolean.class, blocker)) {
                    if (System.nanoTime() > deadline) throw new AssertionError("Placement did not wait on eligibility");
                    Thread.sleep(10);
                }
                gate.commit();
                error(placement.get(5, TimeUnit.SECONDS), 409, "ORDER_NOT_SELLABLE");
            } finally {
                gate.rollback();
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class))
                .isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void countAndContentShareSnapshotEvenForEmptyPage(int page) throws Exception {
        ok(write("", place(command, line(sku, 1))));
        var result = interleave(
                "count(",
                () -> read(root + "?size=1&page=" + page),
                () -> ok(write("", place(UUID.randomUUID(), line(sku, 1)))));
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1 - page));
        if (page == 0) result.andExpect(jsonPath("$.content[0].orderId").value(command.toString()));
        read(root).andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void dictionaryRenameCommitsDuringPlacementWithoutTearingOrRewritingLabels() throws Exception {
        UUID option = UUID.randomUUID();
        UUID value = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO variant_options(id,code,name,status,created_at,created_by,updated_at,updated_by)
                VALUES (?,'shade','Shade','ACTIVE',now(),?,now(),?)
                """, option, owner, owner);
        jdbc.update("""
                INSERT INTO variant_option_values(id,option_id,code,name,status,position,created_at,created_by,updated_at,updated_by)
                VALUES (?,?,'red','Red','ACTIVE',0,now(),?,now(),?)
                """, value, option, owner, owner);
        UUID other = stock("TWO", 4);
        var a = line(selectedSku(sku, option, value, "A"), 1);
        var b = line(selectedSku(other, option, value, "B"), 1);
        var transaction = new TransactionTemplate(transactions);
        ok(interleave(
                "variant_option_values",
                () -> write("", place(command, a, b)),
                () -> transaction.execute(tx -> {
                    jdbc.update("UPDATE variant_options SET name='Color' WHERE id=?", option);
                    return jdbc.update("UPDATE variant_option_values SET name='Crimson' WHERE id=?", value);
                })));
        UUID later = UUID.randomUUID();
        ok(write("", place(later, a, b)));
        for (int index = 0; index < 2; index++) {
            String selection = "$.lines[" + index + "].selections[0]";
            read(root + "/" + command)
                    .andExpect(jsonPath(selection + ".optionName").value("Shade"))
                    .andExpect(jsonPath(selection + ".valueName").value("Red"));
            read(root + "/" + later)
                    .andExpect(jsonPath(selection + ".optionName").value("Color"))
                    .andExpect(jsonPath(selection + ".valueName").value("Crimson"));
        }
    }

    private UUID selectedSku(UUID base, UUID option, UUID value, String code) throws Exception {
        var id = UUID.randomUUID();
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            jdbc.update("INSERT INTO product_options SELECT product_id,?,0 FROM skus WHERE id=?", option, base);
            jdbc.update("""
                    INSERT INTO skus(id,shop_id,product_id,code,combination_key,status,base_price,created_at,created_by,updated_at,updated_by)
                    SELECT ?,shop_id,product_id,?,?,'ACTIVE',123,now(),?,now(),? FROM skus WHERE id=?
                    """, id, code, option + "=" + value, owner, owner, base);
            jdbc.update("INSERT INTO sku_option_values VALUES (?,?,?)", id, option, value);
        });
        ok(send("/api/shops/" + shop + "/inventory/" + id + "/adjustments", "stock", """
                {"adjustmentId":"%s","reason":"CORRECTION","delta":4,"expectedVersion":0}
                """.formatted(UUID.randomUUID())));
        return id;
    }

    @Test
    void afterSalesCountAndPageUseTheSameSnapshot() throws Exception {
        var order = shipped(line(sku, 1));
        token("read", owner, "after-sales:read");
        interleave("count(", () -> read(cases()), () -> ok(send(cases(), "as", open(UUID.randomUUID(), order, true))))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());
        read(cases()).andExpect(jsonPath("$.totalElements").value(1));
    }

    // Commit another connection's write immediately after PostgreSQL executes the first matching read.
    private ResultActions interleave(String match, Callable<ResultActions> request, Callable<?> mutation)
            throws Exception {
        var config = dsl.configuration();
        var original = config.executeListenerProviders();
        var reads = new AtomicInteger();
        var reader = Thread.currentThread();
        try (var worker = Executors.newSingleThreadExecutor()) {
            config.setAppending(ExecuteListener.onExecuteEnd(ctx -> {
                if (Thread.currentThread() != reader
                        || !ctx.sql().toLowerCase(Locale.ROOT).contains(match)
                        || reads.incrementAndGet() != 1) return;
                try {
                    worker.submit(mutation).get(5, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }));
            var result = request.call();
            assertThat(reads.get()).isOne();
            return result;
        } finally {
            config.set(original);
        }
    }
}
