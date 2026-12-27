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
abstract class OrderFixture {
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
    MockMvc mvc;

    @MockitoBean
    JwtDecoder decoder;

    final UUID owner = UUID.randomUUID();
    final UUID command = UUID.randomUUID();
    UUID shop;
    UUID sku;

    String root;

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

    UUID stock(String code, int count) throws Exception {
        UUID id = sku(jdbc, shop, owner, code, "Product " + code);
        jdbc.update(
                "UPDATE products SET publication_status='PUBLISHED' WHERE id=(SELECT product_id FROM skus WHERE id=?)",
                id);
        if (count > 0)
            send("/api/shops/" + shop + "/inventory/" + id + "/adjustments", "stock", """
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

    String cases() {
        return root.replace("/orders", "/after-sales");
    }

    String open(UUID id, UUID order, boolean failed) {
        return """
{"caseId":"%s","orderId":"%s","expectedOrderVersion":%d,"reason":"return"%s}
""".formatted(id, order, failed ? 2 : 3, failed ? ",\"noCodCollectedConfirmed\":true" : "");
    }

    UUID shipped(String... lines) throws Exception {
        UUID order = UUID.randomUUID();
        ok(write("", place(order, lines)));
        ok(write("/" + order + "/confirm", action(0, "")));
        ok(write("/" + order + "/ship", action(1, ",\"handoverConfirmed\":true")));
        return order;
    }

    String delivery() {
        return action(2, ",\"deliveryAndCollectionConfirmed\":true");
    }

    String line(UUID id, int qty) {
        return """
                {"skuId":"%s","quantity":%d,"expectedUnitPrice":"123"}
                """.formatted(id, qty).trim();
    }

    String place(UUID id, String... lines) {
        return """
                {"orderId":"%s","recipientName":"  Sample %%  ","phone":"0123","address":"Test street","lines":[%s]}
                """.formatted(id, String.join(",", lines));
    }

    String action(int version, String fields) {
        return """
                {"commandId":"%s","expectedVersion":%d%s}
                """.formatted(UUID.randomUUID(), version, fields);
    }

    ResultActions send(String path, String permission, String body) throws Exception {
        return mvc.perform(post(path)
                .header("Authorization", "Bearer " + permission)
                .contentType("application/json")
                .content(body));
    }

    ResultActions read(String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer read"));
    }

    ResultActions write(String path, String body) throws Exception {
        return send(root + path, path.isEmpty() ? "create" : "write", body);
    }

    String ok(ResultActions response) throws Exception {
        return response.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    void error(ResultActions response, int statusCode, String code) throws Exception {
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
}
