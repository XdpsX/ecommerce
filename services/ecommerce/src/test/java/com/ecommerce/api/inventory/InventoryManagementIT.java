package com.ecommerce.api.inventory;

import static com.ecommerce.api.inventory.InventoryMigrationIT.shop;
import static com.ecommerce.api.inventory.InventoryMigrationIT.sku;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doCallRealMethod;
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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.product.dto.ProductPublicationRequest;
import com.ecommerce.api.product.dto.ProductPublicationStatus;
import com.ecommerce.api.product.dto.SkuUpdateRequest;
import com.ecommerce.api.product.service.ProductPublicationService;
import com.ecommerce.api.product.service.SkuService;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shop.application.exception.ShopError;
import com.ecommerce.api.shop.application.service.ShopService;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class InventoryManagementIT {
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

    @Autowired
    SkuService skus;

    @Autowired
    ProductPublicationService publications;

    @MockitoBean
    JwtDecoder decoder;

    @MockitoSpyBean
    ShopService shops;

    private final UUID owner = UUID.randomUUID();
    private final UUID command = UUID.randomUUID();
    private UUID shop;
    private UUID sku;
    private UUID product;
    private String root;

    @BeforeEach
    void setup() {
        shop = shop(jdbc, owner);
        sku = sku(jdbc, shop, owner, "A_1", "First 50%");
        product = jdbc.queryForObject("SELECT product_id FROM skus WHERE id=?", UUID.class, sku);
        root = "/api/shops/" + shop + "/inventory";
        token("write", owner, "inventory:write");
        token("read", owner, "inventory:read");
        token("foreign", UUID.randomUUID(), "inventory:write", "inventory:read");
    }

    private void token(String name, UUID actor, String... permissions) {
        when(decoder.decode(name))
                .thenReturn(Jwt.withTokenValue(name)
                        .header("alg", "RS256")
                        .subject(actor.toString())
                        .claim("permissions", List.of(permissions))
                        .claim("scope", "ecommerce.api")
                        .claim("roles", List.of("SUPER_ADMIN"))
                        .build());
    }

    @AfterEach
    void cleanup() {
        jdbc.execute("DROP FUNCTION IF EXISTS pause_inventory_commit() CASCADE");
        jdbc.execute("TRUNCATE shops, categories CASCADE");
    }

    @Test
    void readsVirtualZeroThenRecordsOpeningCountOnlyOnce() throws Exception {
        read("/" + sku)
                .andExpect(jsonPath("$.onHand").value(0))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(0))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.updatedAt").doesNotExist())
                .andExpect(jsonPath("$.updatedBy").doesNotExist());
        read("/" + sku + "/adjustments").andExpect(jsonPath("$.totalElements").value(0));
        read("").andExpect(jsonPath("$.content[0].version").value(0));
        counts(0);
        error(write(sku, body(0, -1, "LOSS")), 409, "INVENTORY_INSUFFICIENT_STOCK");
        error(write(sku, body(1, 4, "RESTOCK")), 409, "INVENTORY_VERSION_CONFLICT");
        counts(0);
        var zero = body(0, 0, "CORRECTION");
        String original = ok(write(sku, zero)
                .andExpect(jsonPath("$.quantityBefore").value(0))
                .andExpect(jsonPath("$.quantityAfter").value(0))
                .andExpect(jsonPath("$.versionAfter").value(1)));
        assertThat(ok(write(sku, zero))).isEqualTo(original);
        error(write(sku, next(1, 0, "CORRECTION")), 400, "VALIDATION_FAILED");
        read("/" + sku)
                .andExpect(jsonPath("$.onHand").value(0))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedBy").value(owner.toString()));
        counts(1);
    }

    @Test
    void historyAndReplayRetainOriginalReceiptAcrossLaterChangesAndLifecycleTransitions() throws Exception {
        String first = body(0, Integer.MAX_VALUE, "RESTOCK");
        String original = ok(write(sku, first.replace("note-value", "  e\u0301  "))
                .andExpect(jsonPath("$.note").value("é"))
                .andExpect(jsonPath("$.createdBy").value(owner.toString()))
                .andExpect(jsonPath("$.id").value(command.toString())));
        error(write(sku, next(1, 1, "RESTOCK")), 409, "INVENTORY_QUANTITY_LIMIT");
        skus.update(shop, product, sku, new SkuUpdateRequest(0L, null, Status.INACTIVE), owner);
        publications.update(shop, product, new ProductPublicationRequest(1L, ProductPublicationStatus.ARCHIVED), owner);
        ok(write(sku, next(1, -Integer.MAX_VALUE, "DAMAGE"))
                .andExpect(jsonPath("$.quantityBefore").value(Integer.MAX_VALUE))
                .andExpect(jsonPath("$.quantityAfter").value(0))
                .andExpect(jsonPath("$.versionAfter").value(2)));
        skus.update(shop, product, sku, new SkuUpdateRequest(2L, null, Status.ACTIVE), owner);
        assertThat(ok(write(sku, first.replace("note-value", "é")))).isEqualTo(original);
        assertThat(ok(read("/adjustments/" + command))).isEqualTo(original);
        for (String changed : List.of(
                first,
                body(1, Integer.MAX_VALUE, "RESTOCK").replace("note-value", "é"),
                body(0, 1, "RESTOCK").replace("note-value", "é"),
                first.replace("RESTOCK", "CORRECTION").replace("note-value", "é"))) {
            error(write(sku, changed), 409, "INVENTORY_COMMAND_CONFLICT");
        }
        read("/" + sku)
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.onHand").value(0));
        read("/" + sku + "/adjustments?size=1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].versionAfter").value(2));
        read("/" + sku + "/adjustments?page=1&size=1")
                .andExpect(jsonPath("$.content[0].id").value(command.toString()));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM inventory_balances b JOIN inventory_adjustments a ON a.sku_id=b.sku_id
                WHERE b.version=a.version_after AND b.updated_at=a.created_at AND b.updated_by=a.created_by
                """, Integer.class)).isOne();
    }

    @Test
    void filtersCountBeforePagingAndSortsVirtualAndConfirmedZeros() throws Exception {
        UUID second = sku(jdbc, shop, owner, "B01", "Second");
        UUID third = sku(jdbc, shop, owner, "C01", "Third");
        sku(jdbc, shop(jdbc, owner), owner, "A_1", "First 50%");
        skus.update(shop, product, sku, new SkuUpdateRequest(0L, null, Status.INACTIVE), owner);
        ok(write(second, body(0, 0, "CORRECTION")));
        ok(write(third, next(0, 5, "RESTOCK")));
        read("").andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].skuCode").value("A_1"));
        read("?stockState=OUT_OF_STOCK&size=1&page=1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].version").value(1));
        read("?stockState=IN_STOCK")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].onHand").value(5));
        read("?productId=" + product + "&skuStatus=INACTIVE")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].productName").value("First 50%"));
        for (String term : List.of("_", "%", "first", "a_1")) {
            mvc.perform(get(root).param("q", term).header("Authorization", "Bearer read"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].skuId").value(sku.toString()));
        }
        read("?sortBy=onHand&sortDirection=desc")
                .andExpect(jsonPath("$.content[0].skuCode").value("C01"));
        for (String direction : List.of("asc", "desc")) {
            read("?sortBy=updatedAt&sortDirection=" + direction)
                    .andExpect(jsonPath("$.content[2].skuCode").value("A_1"));
        }
        for (String invalid : List.of(
                "?page=-1",
                "?size=101",
                "?sortBy=stock",
                "?sortDirection=up",
                "?q=" + "x".repeat(201),
                "/" + sku + "/adjustments?size=101")) {
            mvc.perform(get(root + invalid).header("Authorization", "Bearer read"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void replayAndLookupRequireCurrentOwnershipPermissionAndMatchingShop() throws Exception {
        String body = body(0, 4, "RESTOCK");
        ok(write(sku, body));
        UUID other = shop(jdbc, owner);
        UUID otherSku = sku(jdbc, other, owner, "B", "Other");
        String otherRoot = "/api/shops/" + other + "/inventory";
        error(
                mvc.perform(get(otherRoot + "/adjustments/" + command).header("Authorization", "Bearer read")),
                404,
                "INVENTORY_ADJUSTMENT_NOT_FOUND");
        for (String suffix : List.of("", "/adjustments", "/activity")) {
            error(
                    mvc.perform(get(root + "/" + otherSku + suffix).header("Authorization", "Bearer read")),
                    404,
                    "INVENTORY_SKU_NOT_FOUND");
        }
        error(write(otherSku, body), 404, "INVENTORY_SKU_NOT_FOUND");
        error(
                mvc.perform(get(root + "/adjustments/" + command).header("Authorization", "Bearer foreign")),
                404,
                "SHOP_NOT_FOUND");
        error(adjust(root, sku, body, "foreign"), 404, "SHOP_NOT_FOUND");
        adjust(root, sku, body, "read").andExpect(status().isForbidden());
        mvc.perform(get(root + "/adjustments/" + command).header("Authorization", "Bearer write"))
                .andExpect(status().isForbidden());
        ok(adjust(otherRoot, otherSku, body, "write"));
        counts(2);
    }

    @Test
    void rejectsInvalidSignsNumbersAndTextBeforeMutation() throws Exception {
        error(
                mvc.perform(get(root).param("q", "a\0b").header("Authorization", "Bearer read")),
                400,
                "VALIDATION_FAILED");
        String valid = body(0, 1, "RESTOCK");
        for (String invalid : List.of(
                body(0, -1, "RESTOCK"),
                body(0, 0, "RESTOCK"),
                body(0, 1, "LOSS"),
                body(0, 1, "DAMAGE"),
                body(-1, 1, "RESTOCK"),
                body(0, Integer.MIN_VALUE, "LOSS"),
                valid.replace("\"RESTOCK\"", "0"),
                valid.replace("\"delta\":1", "\"delta\":1.5"),
                valid.replace("\"delta\":1", "\"delta\":2147483648"),
                valid.replace("\"expectedVersion\":0", "\"expectedVersion\":0.5"),
                valid.replace("note-value", "\\u0000"),
                valid.replace("note-value", "😀".repeat(501)))) {
            write(sku, invalid).andExpect(status().isBadRequest());
        }
        counts(0);
        ok(write(sku, valid.replace("note-value", "😀".repeat(500))));
    }

    @Test
    void identicalFirstWriteWaitsThenReplays() throws Exception {
        String body = body(0, 3, "RESTOCK");
        var race = race(body, sku, body);
        assertThat(ok(race.getLast())).isEqualTo(ok(race.getFirst()));
        counts(1);
    }

    @Test
    void competingFirstCommandSeesCommittedVersion() throws Exception {
        var race = race(body(0, 3, "RESTOCK"), sku, next(0, 1, "RESTOCK"));
        ok(race.getFirst());
        error(race.getLast(), 409, "INVENTORY_VERSION_CONFLICT");
        counts(1);
    }

    @Test
    void failedCommitRollsBackLazyBalanceAndReceiptBeforeWaiterSucceeds() throws Exception {
        var race = race(body(0, 3, "RESTOCK").replace("note-value", "abort"), sku, body(0, 2, "RESTOCK"));
        race.getFirst().andExpect(status().isInternalServerError());
        ok(race.getLast()
                .andExpect(jsonPath("$.versionAfter").value(1))
                .andExpect(jsonPath("$.quantityAfter").value(2)));
        counts(1);
    }

    @Test
    void crossSkuCommandCollisionRollsBackLosingBalance() throws Exception {
        UUID other = sku(jdbc, shop, owner, "B", "Second");
        var race = race(body(0, 3, "RESTOCK"), other, body(0, 3, "RESTOCK"));
        ok(race.getFirst());
        error(race.getLast(), 409, "INVENTORY_COMMAND_CONFLICT");
        read("/" + other).andExpect(jsonPath("$.version").value(0));
        counts(1);
    }

    @Test
    void crossSkuConflictRecoveryRechecksOwnershipAfterRollback() throws Exception {
        UUID other = sku(jdbc, shop, owner, "B", "Second");
        doCallRealMethod()
                .doCallRealMethod()
                .doThrow(new BusinessException(ShopError.SHOP_NOT_FOUND))
                .when(shops)
                .ownedDetail(shop, owner);
        var race = race(body(0, 3, "RESTOCK"), other, body(0, 3, "RESTOCK"));
        ok(race.getFirst());
        error(race.getLast(), 404, "SHOP_NOT_FOUND");
        counts(1);
    }

    @Test
    void manualChangesSerializeWithReserveReleaseAndConsumptionAndPreserveOriginalReceipts() throws Exception {
        enableOrders();
        String opening = body(0, 10, "RESTOCK");
        String original = ok(write(sku, opening));
        jdbc.execute("""
                CREATE FUNCTION pause_inventory_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    PERFORM pg_advisory_xact_lock(425);
                    RETURN NULL;
                END $$;
                CREATE CONSTRAINT TRIGGER pause_commit AFTER INSERT ON inventory_order_events
                    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pause_inventory_commit()
                """);

        UUID first = UUID.randomUUID();
        raceDecrease(() -> place(first), 1);
        read("/" + sku)
                .andExpect(jsonPath("$.reserved").value(3))
                .andExpect(jsonPath("$.available").value(7));
        error(write(sku, next(2, -8, "LOSS")), 409, "INVENTORY_RESERVED_STOCK_CONFLICT");
        error(write(sku, next(2, -11, "LOSS")), 409, "INVENTORY_INSUFFICIENT_STOCK");
        ok(write(sku, next(2, -7, "LOSS")));
        raceDecrease(() -> order("/" + first + "/cancel", """
                {"commandId":"%s","expectedVersion":0,"reason":"changed"}
                """.formatted(UUID.randomUUID())), 3);
        read("/" + sku)
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(3));

        UUID second = UUID.randomUUID();
        ok(place(second));
        ok(order("/" + second + "/confirm", """
                {"commandId":"%s","expectedVersion":0}
                """.formatted(UUID.randomUUID())));
        raceDecrease(() -> order("/" + second + "/ship", """
                {"commandId":"%s","expectedVersion":1,"handoverConfirmed":true}
                """.formatted(UUID.randomUUID())), 5);
        assertThat(ok(write(sku, opening))).isEqualTo(original);
        read("/" + sku)
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.onHand").value(0))
                .andExpect(jsonPath("$.version").value(6));
        read("/" + sku + "/adjustments").andExpect(jsonPath("$.totalElements").value(2));
        String activity = "/" + sku + "/activity";
        var operations = List.of("CONSUME", "RESERVE", "RELEASE", "LOSS", "RESERVE", "RESTOCK");
        var page = read(activity).andExpect(jsonPath("$.totalElements").value(operations.size()));
        for (int i = 0; i < operations.size(); i++) {
            page.andExpect(jsonPath("$.content[%d].versionAfter", i).value(operations.size() - i))
                    .andExpect(jsonPath("$.content[%d].operation", i).value(operations.get(i)));
        }
        page.andExpect(jsonPath("$.content[0].source").value("ORDER"))
                .andExpect(jsonPath("$.content[0].orderId").value(second.toString()))
                .andExpect(jsonPath("$.content[0].reservedBefore").value(3))
                .andExpect(jsonPath("$.content[0].reservedAfter").value(0))
                .andExpect(jsonPath("$.content[5].source").value("MANUAL"))
                .andExpect(jsonPath("$.content[5].reservedBefore").doesNotExist())
                .andExpect(jsonPath("$.content[5].reservedAfter").doesNotExist());
        read(activity + "?size=2&page=3")
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.content").isEmpty());
        mvc.perform(get(root + activity).header("Authorization", "Bearer order"))
                .andExpect(status().isForbidden());
        for (String sql : List.of(
                "DELETE FROM inventory_order_events",
                "UPDATE inventory_order_events SET created_at=now()",
                "UPDATE inventory_order_allocations SET state='RESERVED'",
                "UPDATE inventory_order_allocations SET quantity=1",
                "DELETE FROM inventory_order_allocations")) {
            assertThatThrownBy(() -> jdbc.update(sql)).as(sql).isInstanceOf(DataAccessException.class);
        }
    }

    @Test
    void failedEventInsertOrBalanceUpdateRollsBackPlacement() throws Exception {
        enableOrders();
        ok(write(sku, body(0, 10, "RESTOCK")));
        UUID id = UUID.randomUUID();
        jdbc.execute("""
                CREATE FUNCTION pause_inventory_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    RAISE EXCEPTION 'forced stock failure';
                END $$;
                CREATE TRIGGER fail_effect BEFORE INSERT ON inventory_order_events
                    FOR EACH ROW EXECUTE FUNCTION pause_inventory_commit();
                CREATE TRIGGER fail_balance BEFORE UPDATE ON inventory_balances
                    FOR EACH ROW EXECUTE FUNCTION pause_inventory_commit()
                """);
        for (String trigger : List.of("fail_effect ON inventory_order_events", "fail_balance ON inventory_balances")) {
            place(id).andExpect(status().isInternalServerError());
            read("/" + sku)
                    .andExpect(jsonPath("$.reserved").value(0))
                    .andExpect(jsonPath("$.version").value(1));
            assertThat(jdbc.queryForObject("""
                    SELECT (SELECT count(*) FROM orders) + (SELECT count(*) FROM inventory_order_events)
                         + (SELECT count(*) FROM inventory_order_allocations)
                    """, Integer.class)).isZero();
            jdbc.execute("DROP TRIGGER " + trigger);
        }
        ok(place(id));
    }

    private void enableOrders() {
        token("order", owner, "order:create", "order:write");
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' WHERE id=?", shop);
        jdbc.update("UPDATE products SET publication_status='PUBLISHED' WHERE id=?", product);
    }

    private ResultActions place(UUID orderId) throws Exception {
        return order("", """
                {"orderId":"%s","recipientName":"Recipient","phone":"123","address":"Street",
                 "lines":[{"skuId":"%s","quantity":3,"expectedUnitPrice":"123"}]}
                """.formatted(orderId, sku));
    }

    private ResultActions order(String suffix, String json) throws Exception {
        return mvc.perform(post("/api/shops/" + shop + "/orders" + suffix)
                .header("Authorization", "Bearer order")
                .contentType("application/json")
                .content(json));
    }

    private void raceDecrease(Callable<ResultActions> operation, long expected) throws Exception {
        var results = contested(operation, () -> write(sku, next(expected, -1, "LOSS")));
        ok(results.getFirst());
        error(results.getLast(), 409, "INVENTORY_VERSION_CONFLICT");
    }

    private List<ResultActions> race(String firstBody, UUID secondSku, String secondBody) throws Exception {
        // Pause the first transaction after its receipt insert, while both unique keys are still uncommitted.
        jdbc.execute("""
                CREATE FUNCTION pause_inventory_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    PERFORM pg_advisory_xact_lock(425);
                    IF NEW.note='abort' THEN RAISE EXCEPTION 'forced commit failure'; END IF;
                    RETURN NULL;
                END $$;
                CREATE CONSTRAINT TRIGGER pause_commit AFTER INSERT ON inventory_adjustments
                    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pause_inventory_commit()
                """);
        return contested(() -> write(sku, firstBody), () -> write(secondSku, secondBody));
    }

    private List<ResultActions> contested(Callable<ResultActions> leading, Callable<ResultActions> waiting)
            throws Exception {
        try (var workers = Executors.newFixedThreadPool(2);
                var gate = jdbc.getDataSource().getConnection();
                var statement = gate.createStatement()) {
            gate.setAutoCommit(false);
            try (var lock = statement.executeQuery("SELECT pg_backend_pid(), pg_advisory_xact_lock(425)")) {
                lock.next();
                int blocker = lock.getInt(1);
                var first = workers.submit(leading);
                int writer = awaitBlockedBy(blocker);
                var second = workers.submit(waiting);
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
                        AND (query='COMMIT' OR lower(query) LIKE '%inventory%')
                    """, Integer.class, blocker);
            if (!waiting.isEmpty()) return waiting.getFirst();
            Thread.sleep(10);
        }
        throw new AssertionError("No Inventory writer reached blocker " + blocker);
    }

    private String body(long expected, int delta, String reason) {
        return """
                {"adjustmentId":"%s","expectedVersion":%d,"delta":%d,"reason":"%s","note":"note-value"}
                """.formatted(command, expected, delta, reason);
    }

    private String next(long expected, int delta, String reason) {
        return body(expected, delta, reason)
                .replace(command.toString(), UUID.randomUUID().toString());
    }

    private ResultActions read(String suffix) throws Exception {
        return mvc.perform(get(root + suffix).header("Authorization", "Bearer read"))
                .andExpect(status().isOk());
    }

    private ResultActions write(UUID id, String json) throws Exception {
        return adjust(root, id, json, "write");
    }

    private ResultActions adjust(String path, UUID id, String json, String token) throws Exception {
        return mvc.perform(post(path + "/" + id + "/adjustments")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(json));
    }

    private String ok(ResultActions response) throws Exception {
        return response.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void error(ResultActions response, int statusCode, String code) throws Exception {
        response.andExpect(status().is(statusCode)).andExpect(jsonPath("$.code").value(code));
    }

    private void counts(int count) {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_balances", Integer.class))
                .isEqualTo(count);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_adjustments", Integer.class))
                .isEqualTo(count);
    }
}
