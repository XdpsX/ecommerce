package com.ecommerce.api.inventory;

import static com.ecommerce.api.inventory.InventoryMigrationIT.shop;
import static com.ecommerce.api.inventory.InventoryMigrationIT.sku;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
public abstract class OrderFixture {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MockMvc mvc;

    @MockitoBean
    JwtDecoder decoder;

    protected final UUID owner = UUID.randomUUID();
    protected final UUID command = UUID.randomUUID();
    protected UUID shop;
    protected UUID sku;

    protected String root;

    void token(String name, UUID actor, String... permissions) {
        when(decoder.decode(name))
                .thenReturn(Jwt.withTokenValue(name)
                        .header("alg", "RS256")
                        .subject(actor.toString())
                        .claim("permissions", List.of(permissions))
                        .claim("scope", "ecommerce.api")
                        .claim("roles", List.of("SUPER_ADMIN"))
                        .build());
    }

    @BeforeEach
    void setup() throws Exception {
        shop = shop(jdbc, owner);
        root = "/api/shops/" + shop + "/orders";
        token("create", owner, "order:create");
        token("read", owner, "order:read");
        token("write", owner, "order:write");
        token("foreign", UUID.randomUUID(), "order:create", "order:read", "order:write");
        token("as", owner, "after-sales:read", "after-sales:write");
        token("stock", owner, "inventory:write");
        sku = stock("ONE", 5);
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' WHERE id=?", shop);
    }

    protected UUID stock(String code, int count) throws Exception {
        return stock(shop, code, count);
    }

    protected UUID stock(UUID shopId, String code, int count) throws Exception {
        UUID id = sku(jdbc, shopId, owner, code, "Product " + code);
        jdbc.update(
                "UPDATE products SET publication_status='PUBLISHED' WHERE id=(SELECT product_id FROM skus WHERE id=?)",
                id);
        if (count > 0)
            send("/api/shops/" + shopId + "/inventory/" + id + "/adjustments", "stock", """
            {"adjustmentId":"%s","reason":"CORRECTION","delta":%d,"expectedVersion":0}
            """.formatted(
                                    UUID.randomUUID(), count))
                    .andExpect(status().isOk());
        return id;
    }

    @AfterEach
    void cleanup() {
        jdbc.execute("DROP FUNCTION IF EXISTS pause_order_commit() CASCADE");
        jdbc.execute("TRUNCATE shops,categories CASCADE");
    }

    protected String cases() {
        return root.replace("/orders", "/after-sales");
    }

    protected String open(UUID id, UUID order, boolean failed) {
        return """
{"caseId":"%s","orderId":"%s","expectedOrderVersion":%d,"reason":"return"%s}
""".formatted(id, order, failed ? 2 : 3, failed ? ",\"noCodCollectedConfirmed\":true" : "");
    }

    protected UUID shipped(String... lines) throws Exception {
        UUID order = UUID.randomUUID();
        ok(write("", place(order, lines)));
        ok(write("/" + order + "/confirm", action(0, "")));
        ok(write("/" + order + "/ship", action(1, ",\"handoverConfirmed\":true")));
        return order;
    }

    protected String delivery() {
        return action(2, ",\"deliveryAndCollectionConfirmed\":true");
    }

    protected String line(UUID id, int qty) {
        return """
                {"skuId":"%s","quantity":%d,"expectedUnitPrice":"123"}
                """.formatted(id, qty).trim();
    }

    protected String place(UUID id, String... lines) {
        return """
                {"orderId":"%s","recipientName":"  Sample %%  ","phone":"0123","address":"Test street","lines":[%s]}
                """.formatted(id, String.join(",", lines));
    }

    protected String action(int version, String fields) {
        return """
                {"commandId":"%s","expectedVersion":%d%s}
                """.formatted(UUID.randomUUID(), version, fields);
    }

    protected ResultActions send(String path, String permission, String body) throws Exception {
        return mvc.perform(post(path)
                .header("Authorization", "Bearer " + permission)
                .contentType("application/json")
                .content(body));
    }

    protected ResultActions read(String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer read"));
    }

    protected ResultActions write(String path, String body) throws Exception {
        return send(root + path, path.isEmpty() ? "create" : "write", body);
    }

    protected String ok(ResultActions response) throws Exception {
        return response.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    protected void error(ResultActions response, int statusCode, String code) throws Exception {
        response.andExpect(status().is(statusCode)).andExpect(jsonPath("$.code").value(code));
    }

    String receive(UUID skuId, int qty, boolean failed) {
        return action(
                0,
                ",\"allUnitsReceived\":true,\"inspectionNote\":\"checked\",\"lines\":[{\"skuId\":\"" + skuId
                        + "\",\"restockQuantity\":" + qty + "}]" + (failed ? ",\"noCodCollectedConfirmed\":true" : ""));
    }

    UUID returned(boolean failed) throws Exception {
        var order = shipped(line(sku, 2));
        if (!failed) ok(write("/" + order + "/deliver", delivery()));
        var id = UUID.randomUUID();
        ok(send(cases(), "as", open(id, order, failed)));
        return id;
    }

    String refund(UUID command) {
        return """
{"commandId":"%s","expectedVersion":1,"refundCompleted":true,"externalReference":" REF "}
""".formatted(command);
    }

    protected List<String> shopHistory() {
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
                        "select jsonb_agg(row_data order by row_data)::text from (select to_jsonb(t) - 'customer_subject' - 'checkout_cart_version' row_data from "
                                + table + " t) rows",
                        String.class))
                .toList();
    }

    protected List<ResultActions> race(Callable<ResultActions> firstWrite, Callable<ResultActions> secondWrite)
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
                var first = workers.submit(firstWrite);
                int writer = awaitBlockedBy(blocker);
                var second = workers.submit(secondWrite);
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
