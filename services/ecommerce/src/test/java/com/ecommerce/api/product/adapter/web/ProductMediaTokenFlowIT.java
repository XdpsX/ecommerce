package com.ecommerce.api.product.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.ecommerce.api.adapter.web.support.IdentityEcommerceFixture;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
class ProductMediaTokenFlowIT extends IdentityEcommerceFixture {
    private static final CountDownLatch occupied = new CountDownLatch(8);
    private static final CountDownLatch release = new CountDownLatch(1);
    private static volatile String delayedPath;

    @TestConfiguration
    static class AccessDelay {
        @Bean
        Filter delayShopAccess() {
            return (request, response, chain) -> {
                if (((HttpServletRequest) request).getRequestURI().equals(delayedPath)) {
                    occupied.countDown();
                    try {
                        if (!release.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Leaf not released");
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(interrupted);
                    }
                }
                chain.doFilter(request, response);
            };
        }
    }

    private static Process media;
    private static String mediaUri;
    private static String ecommerceUri;
    private static String mediaJdbcUrl;

    @DynamicPropertySource
    static void mediaProperties(DynamicPropertyRegistry registry) {
        startFixture();
        try {
            ecommerceUri = "http://127.0.0.1:" + freePort();
            mediaUri = "http://127.0.0.1:" + freePort();
            try (var connection = DriverManager.getConnection(jdbcUrl, dbUsername, dbPassword);
                    var statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE product_media");
            }
            mediaJdbcUrl =
                    "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/product_media";
            startMedia();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not start the real Product to Media return-hop fixture.", exception);
        }
        registry.add("server.port", () -> URI.create(ecommerceUri).getPort());
        registry.add("media.uri", () -> mediaUri);
    }

    @AfterAll
    static void stopMedia() throws Exception {
        if (media != null) {
            media.destroy();
            if (!media.waitFor(10, TimeUnit.SECONDS)) media.destroyForcibly();
            media = null;
        }
    }

    @Test
    void realIssuedOwnerTokenCompletesBothReturnHopsAndRecoversAfterMediaOutage() throws Exception {
        String token = authorizeAndExchange("openid ecommerce.api media.api", "cross-service.shop-owner", PASSWORD);
        String noMediaScope = authorizeAndExchange("openid ecommerce.api", "cross-service.shop-owner", PASSWORD);
        UUID shop = shop(shopOwnerId);
        UUID otherOwnedShop = shop(shopOwnerId);
        UUID foreignShop = shop(UUID.randomUUID());
        UUID product = product(shop);
        UUID otherProduct = product(otherOwnedShop);
        UUID foreignProduct = product(foreignShop);
        UUID image = asset(shop);
        UUID otherImage = asset(otherOwnedShop);
        UUID replacement = asset(shop);
        UUID foreignImage = asset(foreignShop);

        assertThat(assign(shop, product, replacement, 0, noMediaScope).statusCode())
                .isEqualTo(401);
        JdbcTemplate identityJdbc = new JdbcTemplate(new DriverManagerDataSource(jdbcUrl, dbUsername, dbPassword));
        identityJdbc.update("""
                DELETE FROM role_permissions WHERE role_id=(SELECT id FROM roles WHERE code='SHOP_OWNER')
                AND permission_id=(SELECT id FROM permissions WHERE code='shop-media:read' AND audience='media-api')
                """);
        try {
            String noMediaRead =
                    authorizeAndExchange("openid ecommerce.api media.api", "cross-service.shop-owner", PASSWORD);
            assertThat(assign(shop, product, replacement, 0, noMediaRead).statusCode())
                    .isEqualTo(403);
        } finally {
            identityJdbc.update("""
                    INSERT INTO role_permissions(role_id,permission_id)
                    SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
                    WHERE r.code='SHOP_OWNER' AND p.code='shop-media:read' AND p.audience='media-api'
                    ON CONFLICT DO NOTHING
                    """);
        }
        try (var callers = Executors.newVirtualThreadPerTaskExecutor()) {
            var own = callers.submit(() -> assign(shop, product, image, 0, token));
            var otherOwn = callers.submit(() -> assign(otherOwnedShop, otherProduct, otherImage, 0, token));
            var foreign = callers.submit(() -> assign(foreignShop, foreignProduct, foreignImage, 0, token));
            assertThat(own.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(200);
            assertThat(otherOwn.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(200);
            assertThat(foreign.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(404);
        }
        assertThat(assign(otherOwnedShop, otherProduct, image, 1, token).statusCode())
                .isEqualTo(400);
        assertThat(assign(shop, product, foreignImage, 1, token).statusCode()).isEqualTo(400);
        assertThat(request("GET", mediaUri + "/api/shops/" + foreignShop + "/media/" + foreignImage, null, token)
                        .statusCode())
                .isEqualTo(404);

        // The Media lifecycle remains independent after the verified snapshot is committed.
        JdbcTemplate mediaJdbc = new JdbcTemplate(new DriverManagerDataSource(mediaJdbcUrl, dbUsername, dbPassword));
        mediaJdbc.update("UPDATE media_assets SET status='DELETED', deleted_at=now() WHERE id=?", image);
        String galleryUrl = ecommerceUri + "/api/shops/" + shop + "/products/" + product + "/gallery";
        var saved = JsonMapper.builder()
                .build()
                .readTree(request("GET", galleryUrl, null, token).body());
        String retained = "{\"expectedVersion\":1,\"entries\":[{\"id\":\""
                + saved.path("entries").get(0).path("id").stringValue()
                + "\",\"mediaId\":\"" + image + "\"}],\"clearSkuImageEntryIds\":[]}";
        assertThat(request("PUT", galleryUrl, retained, token).statusCode()).isEqualTo(200);
        // Exhaust the eight metadata permits on real return hops, without holding Product locks.
        delayedPath = "/api/shops/" + shop + "/access";
        try (var callers = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = new ArrayList<Future<HttpResponse<String>>>();
            try {
                for (int i = 0; i < 8; i++) {
                    requests.add(callers.submit(() -> assign(shop, product, replacement, 1, token)));
                }
                assertThat(occupied.await(6, TimeUnit.SECONDS)).isTrue();
                var overflow = callers.submit(() -> assign(shop, product, replacement, 1, token));
                assertThat(overflow.get(2, TimeUnit.SECONDS).statusCode()).isEqualTo(503);
                assertThat(request("GET", galleryUrl, null, token).statusCode()).isEqualTo(200);
                assertThat(request("PUT", galleryUrl, retained, token).statusCode())
                        .isEqualTo(200);
                for (var timedOut : requests) {
                    assertThat(timedOut.get(6, TimeUnit.SECONDS).statusCode()).isEqualTo(503);
                }
            } finally {
                delayedPath = null;
                release.countDown();
            }
        }
        assertThat(assign(shop, product, foreignImage, 1, token).statusCode()).isEqualTo(400);
        stopMedia();
        assertThat(request("PUT", galleryUrl, retained, token).statusCode()).isEqualTo(200);
        assertThat(assign(shop, product, replacement, 1, token).statusCode()).isEqualTo(503);
        assertThat(jdbc.queryForObject("SELECT version FROM products WHERE id=?", Long.class, product))
                .isEqualTo(1);
        startMedia();
        assertThat(assign(shop, product, replacement, 1, token).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT version FROM products WHERE id=?", Long.class, product))
                .isEqualTo(2);
        assertThat(mediaJdbc.queryForObject("SELECT status FROM media_assets WHERE id=?", String.class, replacement))
                .isEqualTo("READY");
    }

    @Test
    void issuedInventoryClaimsAuthorizeOnlyCurrentShopAndRequireFreshPermissions() throws Exception {
        String owner = authorizeAndExchange("openid ecommerce.api", "cross-service.shop-owner", PASSWORD);
        String admin = authorizeAndExchange("openid ecommerce.api", USERNAME, PASSWORD);
        UUID shop = shop(shopOwnerId);
        UUID sku = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO skus(id,shop_id,product_id,code,combination_key,status,created_at,created_by,updated_at,updated_by)
            VALUES (?,?,?,'INV-1','','INACTIVE',now(),?,now(),?)
            """, sku, shop, product(shop), shopOwnerId, shopOwnerId);
        String base = ecommerceUri + "/api/shops/";
        String path = "/inventory/" + sku;
        String url = base + shop + path;
        String body = """
                {"adjustmentId":"%s","delta":10,"reason":"CORRECTION","expectedVersion":0}
                """.formatted(UUID.randomUUID());
        String claims = new String(Base64.getUrlDecoder().decode(owner.split("[.]")[1]), StandardCharsets.UTF_8);
        assertThat(claims)
                .contains(
                        "after-sales:read",
                        "after-sales:write",
                        "inventory:read",
                        "inventory:write",
                        "order:create",
                        "order:read",
                        "order:write");
        assertThat(request("POST", url + "/adjustments", body, owner).statusCode())
                .isEqualTo(200);
        var detail = request("GET", url, null, owner);
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(JsonMapper.builder()
                        .build()
                        .readTree(detail.body())
                        .path("onHand")
                        .asInt())
                .isEqualTo(10);
        for (UUID other : List.of(shop(shopOwnerId), shop(UUID.randomUUID()))) {
            assertThat(request("GET", base + other + path, null, owner).statusCode())
                    .isEqualTo(404);
            assertThat(request("POST", base + other + path + "/adjustments", body, owner)
                            .statusCode())
                    .isEqualTo(404);
        }
        assertThat(request("GET", url, null, admin).statusCode()).isEqualTo(403);
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' WHERE id=?", shop);
        jdbc.update("UPDATE products SET publication_status='PUBLISHED' WHERE shop_id=?", shop);
        jdbc.update("UPDATE skus SET status='ACTIVE',base_price=123 WHERE id=?", sku);
        var orderId = UUID.randomUUID();
        String orders = base + shop + "/orders";
        String placement = """
                {"orderId":"%s","recipientName":"Test","phone":"0123","address":"Test","lines":[{"skuId":"%s","quantity":2,"expectedUnitPrice":"123"}]}
                """.formatted(orderId, sku);
        String confirm = """
                {"commandId":"%s","expectedVersion":0}
                """.formatted(UUID.randomUUID());
        assertThat(request("POST", orders, placement, owner).statusCode()).isEqualTo(200);
        assertThat(request("POST", orders + "/" + orderId + "/confirm", confirm, owner)
                        .statusCode())
                .isEqualTo(200);
        assertThat(request("GET", orders + "/" + orderId, null, owner).statusCode())
                .isEqualTo(200);
        assertThat(request("GET", orders + "/" + orderId, null, admin).statusCode())
                .isEqualTo(403);
        for (UUID other : List.of(shop(shopOwnerId), shop(UUID.randomUUID()))) {
            assertThat(request("GET", base + other + "/orders/" + orderId, null, owner)
                            .statusCode())
                    .isEqualTo(404);
        }
        JdbcTemplate identity = new JdbcTemplate(new DriverManagerDataSource(jdbcUrl, dbUsername, dbPassword));
        verifyAfterSales(identity, shop, orderId, owner, admin);
        identity.update("""
            DELETE FROM role_permissions WHERE role_id=(SELECT id FROM roles WHERE code='SHOP_OWNER')
            AND permission_id IN (SELECT id FROM permissions WHERE code IN ('inventory:write','order:create','order:write') AND audience='ecommerce-api')
            """);
        try {
            String readOnly = authorizeAndExchange("openid ecommerce.api", "cross-service.shop-owner", PASSWORD);
            assertThat(request("GET", url, null, readOnly).statusCode()).isEqualTo(200);
            assertThat(request("GET", orders + "/" + orderId, null, readOnly).statusCode())
                    .isEqualTo(200);
            assertThat(request("POST", orders, placement, readOnly).statusCode())
                    .isEqualTo(403);
            assertThat(request("POST", orders + "/" + orderId + "/confirm", confirm, readOnly)
                            .statusCode())
                    .isEqualTo(403);
            assertThat(request("POST", url + "/adjustments", body, readOnly).statusCode())
                    .isEqualTo(403);
        } finally {
            identity.update("""
                INSERT INTO role_permissions(role_id,permission_id)
                SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
                WHERE r.code='SHOP_OWNER' AND p.code IN ('inventory:write','order:create','order:write') AND p.audience='ecommerce-api'
                """);
        }
    }

    private UUID shop(UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shops(id,owner_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,'Shop',?,now(),?,now(),?)",
                id,
                owner,
                "flow-shop-" + id,
                owner,
                owner);
        return id;
    }

    private UUID product(UUID shop) {
        UUID id = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO categories(id,name,slug,status,visibility,display_order,version,created_at,created_by,updated_at,updated_by) VALUES (?,'Category',?,'ACTIVE','PRIVATE',(SELECT coalesce(max(display_order),-1)+1 FROM categories WHERE parent_id IS NULL),0,now(),?,now(),?)",
                category,
                "flow-category-" + category,
                shopOwnerId,
                shopOwnerId);
        jdbc.update(
                "INSERT INTO products(id,shop_id,category_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'Product',?,now(),?,now(),?)",
                id,
                shop,
                category,
                "flow-product-" + id,
                shopOwnerId,
                shopOwnerId);
        return id;
    }

    private UUID asset(UUID shop) {
        UUID id = UUID.randomUUID();
        new JdbcTemplate(new DriverManagerDataSource(mediaJdbcUrl, dbUsername, dbPassword))
                .update("""
                        INSERT INTO media_assets(id,uploader_administrator_id,status,media_type,byte_size,width,height,
                            provider_public_id,provider_asset_id,created_at,updated_at,uploaded_at,
                            scope_type,shop_id,expected_resource_type,expected_delivery_type)
                        VALUES (?,?,'READY','image/png',10,1,1,?,?,now(),now(),now(),'SHOP',?,'image','upload')
                        """, id, shopOwnerId, "product-flow/" + id, "provider-" + id, shop);
        return id;
    }

    private HttpResponse<String> assign(UUID shop, UUID product, UUID image, long version, String token)
            throws Exception {
        return request(
                "PUT",
                ecommerceUri + "/api/shops/" + shop + "/products/" + product + "/gallery",
                "{\"expectedVersion\":" + version + ",\"entries\":[{\"id\":null,\"mediaId\":\"" + image
                        + "\"}],\"clearSkuImageEntryIds\":[]}",
                token);
    }

    private static HttpResponse<String> request(String method, String url, String body, String token) throws Exception {
        try (HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
            return client.send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(8))
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .method(
                                    method,
                                    body == null
                                            ? HttpRequest.BodyPublishers.noBody()
                                            : HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void startMedia() throws Exception {
        Path jar = Path.of("..", "media", "target", "media-0.0.1-SNAPSHOT.jar")
                .toAbsolutePath()
                .normalize();
        if (!Files.isRegularFile(jar))
            throw new IllegalStateException("Build the Media JAR before running this test: " + jar);
        ProcessBuilder process = new ProcessBuilder("java", "-jar", jar.toString());
        process.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        var environment = process.environment();
        environment.put("MEDIA_DB_URL", mediaJdbcUrl);
        environment.put("MEDIA_DB_USERNAME", dbUsername);
        environment.put("MEDIA_DB_PASSWORD", dbPassword);
        environment.put("MEDIA_PORT", Integer.toString(URI.create(mediaUri).getPort()));
        environment.put("MEDIA_ECOMMERCE_URI", ecommerceUri);
        environment.put("IDENTITY_ISSUER", issuer);
        environment.put("IDENTITY_JWK_SET_URI", issuer + "/oauth2/jwks");
        environment.put("MEDIA_CLEANUP_ENABLED", "false");
        environment.put("MEDIA_DIRECT_UPLOAD_ENABLED", "false");
        environment.put("CLOUDINARY_CLOUD_NAME", "test-cloud");
        environment.put("CLOUDINARY_API_KEY", "test-key");
        environment.put("CLOUDINARY_API_SECRET", "test-secret");
        media = process.start();
        try (HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build()) {
            long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
            while (System.nanoTime() < deadline) {
                if (!media.isAlive()) throw new IllegalStateException("Media exited before readiness.");
                try {
                    var response = client.send(
                            HttpRequest.newBuilder(URI.create(mediaUri + "/api/admin/media/" + UUID.randomUUID()))
                                    .timeout(Duration.ofSeconds(1))
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.discarding());
                    if (response.statusCode() == 401) return;
                } catch (Exception ignored) {
                    // The real process is still starting.
                }
                Thread.sleep(100);
            }
        }
        throw new IllegalStateException("Media did not become ready within 90 seconds.");
    }

    private void verifyAfterSales(JdbcTemplate identity, UUID shop, UUID order, String owner, String admin)
            throws Exception {
        String base = ecommerceUri + "/api/shops/";
        String path = base + shop + "/after-sales";
        String context = base + shop + "/orders/" + order + "/after-sales-context";
        UUID id = UUID.randomUUID();
        String body = """
{"caseId":"%s","orderId":"%s","expectedOrderVersion":2,"noCodCollectedConfirmed":true,"reason":"failed"}
""".formatted(id, order);
        assertThat(request("POST", base + shop + "/orders/" + order + "/ship", """
{"commandId":"%s","expectedVersion":1,"handoverConfirmed":true}
""".formatted(UUID.randomUUID()), owner)
                        .statusCode())
                .isEqualTo(200);
        assertThat(request("GET", path, null, admin).statusCode()).isEqualTo(403);
        String wrong = authorizeAndExchange("openid media.api", "cross-service.shop-owner", PASSWORD);
        assertThat(request("GET", path, null, wrong).statusCode()).isIn(401, 403);
        assertThat(request("GET", context, null, owner).statusCode()).isEqualTo(200);
        UUID role = identity.queryForObject("select id from roles where code='SHOP_OWNER'", UUID.class);
        var original =
                identity.queryForList("select permission_id from role_permissions where role_id=?", UUID.class, role);
        try {
            identity.update(
                    "delete from role_permissions where role_id=? and permission_id in (select id from permissions where code like 'after-sales:%')",
                    role);
            String neither = authorizeAndExchange("openid ecommerce.api", "cross-service.shop-owner", PASSWORD);
            assertThat(request("GET", path, null, neither).statusCode()).isEqualTo(403);
            assertThat(request("POST", path, body, neither).statusCode()).isEqualTo(403);
            String writer = onlyAfterSales(identity, role, "after-sales:write");
            assertThat(request("GET", context, null, writer).statusCode()).isEqualTo(403);
            var accepted = request("POST", path, body, writer);
            assertThat(accepted.statusCode()).isEqualTo(200);
            assertThat(request("POST", path, body, writer).body()).isEqualTo(accepted.body());
            assertThat(request("GET", path + "/" + id, null, writer).statusCode())
                    .isEqualTo(403);
            String reader = onlyAfterSales(identity, role, "after-sales:read");
            assertThat(request("POST", path, body, reader).statusCode()).isEqualTo(403);
            assertThat(request("GET", path + "/" + id + "/commands/" + id, null, reader)
                            .body())
                    .isEqualTo(accepted.body());
            assertThat(request("GET", context, null, reader).body())
                    .contains("recipientName")
                    .doesNotContain("phone", "address", "note");
            for (String resource : List.of("orders", "inventory", "products"))
                assertThat(request("GET", base + shop + "/" + resource, null, reader)
                                .statusCode())
                        .isEqualTo(403);
            for (UUID other : List.of(shop(shopOwnerId), shop(UUID.randomUUID()))) {
                assertThat(request("GET", base + other + "/after-sales/" + id, null, reader)
                                .statusCode())
                        .isEqualTo(404);
                assertThat(request("POST", base + other + "/after-sales", body, writer)
                                .statusCode())
                        .isEqualTo(404);
            }
        } finally {
            identity.update("delete from role_permissions where role_id=?", role);
            for (UUID permission : original)
                identity.update("insert into role_permissions(role_id,permission_id) values (?,?)", role, permission);
        }
    }

    private String onlyAfterSales(JdbcTemplate db, UUID role, String code) throws Exception {
        db.update("delete from role_permissions where role_id=?", role);
        db.update(
                "insert into role_permissions(role_id,permission_id) select ?,id from permissions where audience='ecommerce-api' and code=?",
                role,
                code);
        return authorizeAndExchange("openid ecommerce.api", "cross-service.shop-owner", PASSWORD);
    }
}
