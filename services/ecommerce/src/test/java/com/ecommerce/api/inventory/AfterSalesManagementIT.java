package com.ecommerce.api.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.ExecuteListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class AfterSalesManagementIT extends OrderFixture {
    @Test
    void openingIsScopedVersionedAndReplayableAfterCancellation() throws Exception {
        var order = shipped(line(sku, 1));
        var id = UUID.randomUUID();
        var body = open(id, order, true);
        send(cases(), "write", body).andExpect(status().isForbidden());
        token("other", UUID.randomUUID(), "after-sales:write");
        send(cases(), "other", body).andExpect(status().isNotFound());
        send(cases(), "as", body.replace("true", "false")).andExpect(status().isBadRequest());
        error(send(cases(), "as", body.replace(":2", ":1")), 409, "AFTER_SALES_ORDER_VERSION_CONFLICT");
        String original = ok(send(cases(), "as", body));
        error(write("/" + order + "/deliver", delivery()), 409, "ORDER_TRANSITION_INVALID");
        error(send(cases(), "as", open(UUID.randomUUID(), order, true)), 409, "AFTER_SALES_CASE_EXISTS");
        error(send(cases(), "as", body.replace("return", "different")), 409, "AFTER_SALES_COMMAND_CONFLICT");
        for (String sql : new String[] {
            "DELETE FROM after_sales_cases",
            "DELETE FROM after_sales_commands",
            "UPDATE after_sales_commands SET payload='{}'",
            "UPDATE after_sales_cases SET order_id=gen_random_uuid(),state='CANCELLED',version=1",
            "INSERT INTO after_sales_cases SELECT shop_id,gen_random_uuid(),order_id,kind,state,version,evidence_id,total,currency,created_at,updated_at FROM after_sales_cases"
        }) assertThatThrownBy(() -> jdbc.execute(sql)).isInstanceOf(DataAccessException.class);
        String cancel = action(0, ",\"reason\":\"withdrawn\"");
        String path = cases() + "/" + id + "/cancel";
        assertThat(ok(send(path, "as", cancel))).isEqualTo(ok(send(path, "as", cancel)));
        assertThat(ok(send(cases(), "as", body))).isEqualTo(original);
        var deliver = delivery();
        String delivered = ok(write("/" + order + "/deliver", deliver));
        var second = UUID.randomUUID();
        ok(send(cases(), "as", open(second, order, false)));
        assertThat(ok(write("/" + order + "/deliver", deliver))).isEqualTo(delivered);
        read(root + "/" + order)
                .andExpect(jsonPath("$.afterSales.caseId").value(second.toString()))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.afterSales.reason").doesNotExist());
    }

    @Test
    void wholeReceiptDistinguishesDamagedFromSellableUnits() throws Exception {
        var id = returned(true);
        String path = cases() + "/" + id + "/receive";
        for (String bad : new String[] {
            receive(sku, 3, true),
            receive(sku, 1, false),
            receive(UUID.randomUUID(), 1, true),
            receive(sku, 1, true).replace(":1}", ":1.1}")
        }) send(path, "as", bad).andExpect(status().isBadRequest());
        for (String table : new String[] {"inventory_balances", "skus", "products", "shops"})
            assertThatThrownBy(() -> jdbc.execute("delete from " + table)).isInstanceOf(DataAccessException.class);
        ok(write("", place(UUID.randomUUID(), line(sku, 1))));
        jdbc.update("update products set publication_status='ARCHIVED'");
        jdbc.update("update skus set status='INACTIVE'");
        jdbc.update("update shops set visibility='PRIVATE',status='PENDING'");
        String body = receive(sku, 1, true);
        String result = ok(send(path, "as", body)
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.lines[0].receivedQuantity").value(2)));
        assertThat(ok(send(path, "as", body))).isEqualTo(result);
        assertThat(jdbc.queryForObject(
                        "select count(*) from inventory_balances where reserved=1 and version=5 and on_hand=4",
                        Integer.class))
                .isOne();
        assertThat(jdbc.queryForObject("select count(*) from inventory_return_events", Integer.class))
                .isOne();
        token("read", owner, "inventory:read");
        read("/api/shops/" + shop + "/inventory/" + sku + "/activity")
                .andExpect(jsonPath("$.content[0].caseId").value(id.toString()))
                .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void allDamagedReceiptChangesNoInventoryVersion() throws Exception {
        var id = returned(false);
        ok(send(cases() + "/" + id + "/receive", "as", receive(sku, 0, false))
                .andExpect(jsonPath("$.state").value("RECEIVED")));
        assertThat(jdbc.queryForObject("select version from inventory_balances", Long.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from inventory_return_events", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select received_quantity from after_sales_inspections", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void overflowAndDeferredFailureRollbackTheWholeInspection() throws Exception {
        var second = stock("SECOND", 2);
        var order = shipped(line(second, 1), line(sku, 2));
        var id = UUID.randomUUID();
        ok(send(cases(), "as", open(id, order, true)));
        String path = cases() + "/" + id + "/receive";
        String body = receive(sku, 1, true);
        send(path, "as", body).andExpect(status().isBadRequest());
        String both = body.replace("}]", "},{\"skuId\":\"" + second + "\",\"restockQuantity\":1}]");
        send(path, "as", both.replace(second.toString(), sku.toString())).andExpect(status().isBadRequest());
        jdbc.execute("""
CREATE FUNCTION pause_order_commit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'test failure'; END $$;
CREATE CONSTRAINT TRIGGER pause_commit AFTER INSERT ON inventory_return_events
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pause_order_commit()
""");
        send(path, "as", both).andExpect(status().is5xxServerError());
        jdbc.execute("DROP FUNCTION pause_order_commit() CASCADE");
        ok(send(
                "/api/shops/" + shop + "/inventory/" + second + "/adjustments",
                "stock",
                action(3, ",\"delta\":2147483646,\"reason\":\"CORRECTION\"").replace("commandId", "adjustmentId")));
        error(send(path, "as", both), 409, "AFTER_SALES_STOCK_LIMIT");
        assertThat(jdbc.queryForObject("select count(*) from after_sales_inspections", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from inventory_return_events", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select state from after_sales_cases", String.class))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("select on_hand from inventory_balances where sku_id=?", Integer.class, sku))
                .isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void manualRefundUsesSnapshotTotalAndRecordsOnce(int sellable) throws Exception {
        var id = returned(false);
        String path = cases() + "/" + id;
        var command = UUID.randomUUID();
        String body = refund(command);
        send(path + "/refund", "as", body).andExpect(status().isConflict());
        String inspection = receive(sku, sellable, false);
        String original = ok(send(path + "/receive", "as", inspection));
        for (String bad : new String[] {
            body.replace("true", "false"),
            body.replace("REF", "😀".repeat(101)),
            body.replace("}", ",\"amount\":246}"),
            body.replace(":1,", ":1.5,")
        }) send(path + "/refund", "as", bad).andExpect(status().isBadRequest());
        String canonical = body.replace("REF", "ế".repeat(99) + "😀");
        String receipt = ok(send(path + "/refund", "as", canonical)
                .andExpect(jsonPath("$.refundAmount").value("246"))
                .andExpect(jsonPath("$.state").value("CLOSED")));
        assertThat(ok(send(path + "/refund", "as", canonical.replace("ế", "e\u0302\u0301"))))
                .isEqualTo(receipt);
        assertThat(ok(send(path + "/receive", "as", inspection))).isEqualTo(original);
        error(send(path + "/refund", "as", body), 409, "AFTER_SALES_COMMAND_CONFLICT");
        send(path + "/refund", "as", refund(UUID.randomUUID())).andExpect(status().isConflict());
        token("read", owner, "after-sales:read");
        assertThat(ok(read(path + "/commands/" + command))).isEqualTo(receipt);
        assertThat(jdbc.queryForObject("select count(*) from inventory_return_events", Integer.class))
                .isEqualTo(sellable > 0 ? 1 : 0);
        assertThat(jdbc.queryForObject("select payment_status from orders", String.class))
                .isEqualTo("COLLECTED");
    }

    @Test
    void zeroAndUncollectedCasesNeverCreateRefund() throws Exception {
        jdbc.update("update skus set base_price=0");
        var order = shipped(line(sku, 1).replace("123\"}", "0\"}"));
        ok(write("/" + order + "/deliver", delivery()));
        var id = UUID.randomUUID();
        ok(send(cases(), "as", open(id, order, false)));
        String path = cases() + "/" + id;
        ok(send(path + "/receive", "as", receive(sku, 0, false))
                .andExpect(jsonPath("$.closureReason").value("ZERO_TOTAL")));
        send(path + "/refund", "as", refund(UUID.randomUUID())).andExpect(status().isConflict());
    }

    @Test
    void missingCollectionReceiptBlocksEligibility() throws Exception {
        var order = shipped(line(sku, 1));
        jdbc.update("update orders set status='DELIVERED',payment_status='COLLECTED',version=3");
        error(send(cases(), "as", open(UUID.randomUUID(), order, false)), 409, "AFTER_SALES_COLLECTION_CONFLICT");
    }

    @Autowired
    DSLContext dsl;

    @Test
    void lostCommitAcknowledgementRequiresExactRecovery() throws Exception {
        var id = returned(false);
        String path = cases() + "/" + id;
        ok(send(path + "/receive", "as", receive(sku, 0, false)));
        var command = UUID.randomUUID();
        var config = dsl.configuration();
        var original = config.executeListenerProviders();
        try {
            config.setAppending(ExecuteListener.onExecuteEnd(ctx -> {
                if (ctx.sql().startsWith("insert into") && ctx.sql().contains("after_sales_commands")) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            throw new TransactionSystemException("Lost commit acknowledgement");
                        }
                    });
                }
            }));
            send(path + "/refund", "as", refund(command)).andExpect(status().is5xxServerError());
        } finally {
            config.set(original);
        }
        token("read", owner, "after-sales:read");
        String durable = ok(read(path + "/commands/" + command));
        assertThat(ok(send(path + "/refund", "as", refund(command)))).isEqualTo(durable);
    }

    @Test
    void boundedReadsAndIndependentHistory() throws Exception {
        var id = returned(false);
        token("read", owner, "after-sales:read");
        read(cases() + "?caseId=" + id + "&state=OPEN&kind=CUSTOMER_RETURN&sort=updatedAt&direction=asc")
                .andExpect(jsonPath("$.totalElements").value(1));
        read(cases() + "/" + id)
                .andExpect(jsonPath("$.order.evidenceId").isNotEmpty())
                .andExpect(jsonPath("$.order.phone").doesNotExist())
                .andExpect(jsonPath("$.timeline[0].action").value("OPEN"));
        for (String q : new String[] {
            "size=101",
            "page=2147483647",
            "sort=total",
            "state=UNKNOWN",
            "createdFrom=2026-01-02T00:00:00Z&createdBefore=2026-01-01T00:00:00Z"
        }) read(cases() + "?" + q).andExpect(status().isBadRequest());
    }

    @Test
    void commandIdsBindOneCasePerShop() throws Exception {
        var one = shipped(line(sku, 1));
        var two = shipped(line(sku, 1));
        var id = UUID.randomUUID();
        ok(send(cases(), "as", open(id, one, true)));
        error(send(cases(), "as", open(id, two, true)), 409, "AFTER_SALES_COMMAND_CONFLICT");
        var second = UUID.randomUUID();
        ok(send(cases(), "as", open(second, two, true)));
        String cancel = action(0, ",\"reason\":\"withdrawn\"");
        ok(send(cases() + "/" + id + "/cancel", "as", cancel));
        error(send(cases() + "/" + second + "/cancel", "as", cancel), 409, "AFTER_SALES_COMMAND_CONFLICT");
        token("read", owner, "after-sales:read");
        read(cases() + "/" + second + "/commands/" + id).andExpect(status().isNotFound());
        shop = InventoryMigrationIT.shop(jdbc, owner);
        root = "/api/shops/" + shop + "/orders";
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' where id=?", shop);
        var other = shipped(line(stock("OTHER", 2), 1));
        ok(send(cases(), "as", open(id, other, true)));
        ok(send(cases() + "/" + id + "/cancel", "as", cancel));
        assertThat(jdbc.queryForObject("select count(*) from after_sales_cases where case_id=?", Integer.class, id))
                .isEqualTo(2);
    }

    @Test
    void maximumAmountIsComputedWithoutFloatingPoint() throws Exception {
        jdbc.update("update skus set base_price=999999999999");
        ok(send(
                "/api/shops/" + shop + "/inventory/" + sku + "/adjustments",
                "stock",
                action(1, ",\"delta\":994,\"reason\":\"CORRECTION\"").replace("commandId", "adjustmentId")));
        var order = shipped(line(sku, 999).replace("123\"}", "999999999999\"}"));
        ok(write("/" + order + "/deliver", delivery()));
        var id = UUID.randomUUID();
        ok(send(cases(), "as", open(id, order, false)));
        var path = cases() + "/" + id;
        ok(send(path + "/receive", "as", receive(sku, 0, false)));
        ok(send(path + "/refund", "as", refund(UUID.randomUUID()))
                .andExpect(jsonPath("$.refundAmount").value("998999999999001")));
    }
}
