package com.ecommerce.api.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.adapter.web.support.SecurityProbeConfiguration;
import com.ecommerce.api.category.application.model.CategoryCreateRequest;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.inventory.InventoryMigrationIT;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import com.sun.net.httpserver.HttpServer;

@SpringBootTest
@AutoConfigureMockMvc
@Import(SecurityProbeConfiguration.class)
@Testcontainers
class ResourceServerSecurityIT {
    @Test
    @Transactional
    void customerRoutesRequireIndependentAudienceScopePermissionAndMatchingSubject() throws Exception {
        String id = UUID.randomUUID().toString();
        UUID owner = UUID.randomUUID();
        UUID shop = InventoryMigrationIT.shop(jdbc, owner);
        String path = "/api/customer/shops/" + shop + "/cart";
        var read = List.of("cart:read");
        String bearer = "Bearer " + token(ISSUER, "storefront-api", read, "storefront.api", id);
        String write = "Bearer " + token(ISSUER, "storefront-api", List.of("cart:write"), "storefront.api", id);
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path)
                        .header("Authorization", "Bearer " + token(ISSUER, "ecommerce-api", read, "storefront.api")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path)
                        .header("Authorization", "Bearer " + token(ISSUER, "storefront-api", read, "ecommerce.api")))
                .andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization", write)).andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.lines").isEmpty());
        mvc.perform(get("/api/workspaces").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(put(path).header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(put(path)
                        .header("Authorization", write)
                        .header("X-Storefront-Subject", id)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":0,\"subject\":\"other\",\"lines\":[]}"))
                .andExpect(status().isBadRequest());
        for (var request : List.of(put(path), post(path + "/imports"))) {
            mvc.perform(request.header("Authorization", write)
                            .header("X-Storefront-Subject", UUID.randomUUID())
                            .contentType("application/json")
                            .content("{}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CART_SESSION_CHANGED"));
        }
        UUID sku = InventoryMigrationIT.sku(jdbc, shop, owner, "CART", "Product");
        UUID product = jdbc.queryForObject("SELECT product_id FROM skus WHERE id=?", UUID.class, sku);
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' WHERE id=?", shop);
        jdbc.update("UPDATE products SET publication_status='PUBLISHED' WHERE id=?", product);
        String lines = """
                [{"productId":"%s","skuId":"%s","quantity":2}]
                """.formatted(product, sku);
        mvc.perform(put(path)
                        .header("Authorization", write)
                        .header("X-Storefront-Subject", id)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":0,\"lines\":" + lines + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        UUID receipt = UUID.randomUUID();
        mvc.perform(post(path + "/imports")
                        .header("Authorization", write)
                        .header("X-Storefront-Subject", id)
                        .contentType("application/json")
                        .content("""
                        {"expectedVersion":1,"importId":"%s","lines":%s}
                        """.formatted(receipt, lines)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultingVersion").value(2));
        mvc.perform(get(path + "/imports/" + receipt).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultingVersion").value(2));
        mvc.perform(get(path).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].quantity").value(4));
    }

    @Test
    void productGalleryPublicationAndSkuImageEnforceIndependentPermissionsAndIngressValidation() throws Exception {
        String root = "/api/shops/" + UUID.randomUUID() + "/products/" + UUID.randomUUID();
        String read = "Bearer " + token(ISSUER, "ecommerce-api", List.of("product:read"), "ecommerce.api");
        String write = "Bearer " + token(ISSUER, "ecommerce-api", List.of("product:write"), "ecommerce.api");
        for (String suffix : List.of("/gallery", "/publication")) {
            mvc.perform(get(root + suffix)).andExpect(status().isUnauthorized());
            mvc.perform(get(root + suffix).header("Authorization", write)).andExpect(status().isForbidden());
            mvc.perform(get(root + suffix).header("Authorization", read)).andExpect(status().isNotFound());
        }
        String image = "/skus/" + UUID.randomUUID() + "/image";
        mvc.perform(put(root + image)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        for (String suffix : List.of("/gallery", "/publication", image)) {
            mvc.perform(put(root + suffix)
                            .header("Authorization", read)
                            .contentType("application/json")
                            .content("{}"))
                    .andExpect(status().isForbidden());
            mvc.perform(put(root + suffix)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content(suffix.equals(image) ? "{\"galleryEntryId\":null}" : "{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void workspaceCapabilitiesRequireEcommerceScopeAndReflectDelegatedPermissions() throws Exception {
        mvc.perform(get("/api/workspaces")
                        .header(
                                "Authorization",
                                "Bearer " + token(ISSUER, "ecommerce-api", List.of(), "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value(false))
                .andExpect(jsonPath("$.shopRead").value(false));
        mvc.perform(get("/api/workspaces")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(
                                                ISSUER,
                                                "ecommerce-api",
                                                List.of("shop:read", "shop:write"),
                                                "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value(false))
                .andExpect(jsonPath("$.shopRead").value(true))
                .andExpect(jsonPath("$.shopWrite").value(true));
        mvc.perform(get("/api/workspaces")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(ISSUER, "ecommerce-api", List.of("shop-admin:write"), "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shopProvision").value(false));
        mvc.perform(get("/api/workspaces")).andExpect(status().isUnauthorized());
    }

    private static final String ISSUER = "https://identity.test";

    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    private static RSAKey signingKey;
    private static HttpServer jwksServer;
    private static ExecutorService identityStubExecutor;
    private static volatile String ownerResponseMode = "eligible";
    private static volatile CountDownLatch ownerRequestsReached;
    private static volatile CountDownLatch ownerRequestsRelease;
    private static final AtomicInteger ownerVerificationRequests = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CategoryService categories;

    @Autowired
    DataSource dataSource;

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterAll
    static void stopJwks() {
        jwksServer.stop(0);
        if (identityStubExecutor != null) identityStubExecutor.shutdownNow();
    }

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        startJwks();
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("identity.issuer", () -> ISSUER);
        registry.add(
                "identity.jwk-set-uri",
                () -> "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks");
        registry.add("identity.audience", () -> "ecommerce-api");
        registry.add(
                "identity.management-uri",
                () -> "http://127.0.0.1:" + jwksServer.getAddress().getPort());
    }

    @AfterEach
    void resetOwnerVerifier() {
        ownerResponseMode = "eligible";
        ownerRequestsReached = null;
        ownerRequestsRelease = null;
        ownerVerificationRequests.set(0);
    }

    private static synchronized void startJwks() {
        if (jwksServer != null) {
            return;
        }
        try {
            signingKey = new RSAKeyGenerator(2048)
                    .keyUse(KeyUse.SIGNATURE)
                    .keyID("ecommerce-it-key")
                    .generate();
            jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] publicJwks = new JWKSet(signingKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            jwksServer.createContext("/jwks", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, publicJwks.length);
                exchange.getResponseBody().write(publicJwks);
                exchange.close();
            });
            identityStubExecutor = Executors.newCachedThreadPool(task -> {
                Thread thread = new Thread(task, "ecommerce-identity-stub");
                thread.setDaemon(true);
                return thread;
            });
            jwksServer.setExecutor(identityStubExecutor);
            jwksServer.createContext("/api/admin/administrators/", exchange -> {
                ownerVerificationRequests.incrementAndGet();
                CountDownLatch reached = ownerRequestsReached;
                CountDownLatch release = ownerRequestsRelease;
                if (reached != null) reached.countDown();
                if (release != null) {
                    try {
                        release.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
                String id = exchange.getRequestURI()
                        .getPath()
                        .substring(exchange.getRequestURI().getPath().lastIndexOf('/') + 1);
                if ("bodyStall".equals(ownerResponseMode)) {
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, 0);
                    try {
                        exchange.getResponseBody().write(("{\"id\":\"" + id + "\"").getBytes(StandardCharsets.UTF_8));
                        exchange.getResponseBody().flush();
                        if (release != null) release.await(10, TimeUnit.SECONDS);
                        exchange.getResponseBody()
                                .write(",\"enabled\":true,\"roleCodes\":[\"SHOP_OWNER\"]}"
                                        .getBytes(StandardCharsets.UTF_8));
                    } catch (IOException ignored) {
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    } finally {
                        exchange.close();
                    }
                    return;
                }
                int statusCode = 200;
                byte[] body;
                switch (ownerResponseMode) {
                    case "missing" -> {
                        statusCode = 404;
                        body = "{}".getBytes(StandardCharsets.UTF_8);
                    }
                    case "unavailable" -> {
                        statusCode = 503;
                        body = "{}".getBytes(StandardCharsets.UTF_8);
                    }
                    case "malformed" -> body = "{".getBytes(StandardCharsets.UTF_8);
                    case "oversized" -> body = " ".repeat(65 * 1024).getBytes(StandardCharsets.UTF_8);
                    case "null" -> body = "null".getBytes(StandardCharsets.UTF_8);
                    case "missingFields" ->
                        body = ("{\"id\":\"" + id + "\",\"roleCodes\":[\"SHOP_OWNER\"]}")
                                .getBytes(StandardCharsets.UTF_8);
                    case "wrongId" ->
                        body = ("{\"id\":\"" + UUID.randomUUID()
                                        + "\",\"enabled\":true,\"roleCodes\":[\"SHOP_OWNER\"]}")
                                .getBytes(StandardCharsets.UTF_8);
                    case "unauthorized" -> {
                        statusCode = 401;
                        body = "{}".getBytes(StandardCharsets.UTF_8);
                    }
                    case "forbidden" -> {
                        statusCode = 403;
                        body = "{}".getBytes(StandardCharsets.UTF_8);
                    }
                    case "disabled" ->
                        body = ("{\"id\":\"" + id + "\",\"enabled\":false,\"roleCodes\":[\"SHOP_OWNER\"]}")
                                .getBytes(StandardCharsets.UTF_8);
                    case "wrongRole" ->
                        body = ("{\"id\":\"" + id + "\",\"enabled\":true,\"roleCodes\":[]}")
                                .getBytes(StandardCharsets.UTF_8);
                    default ->
                        body = ("{\"id\":\"" + id + "\",\"enabled\":true,\"roleCodes\":[\"SHOP_OWNER\"]}")
                                .getBytes(StandardCharsets.UTF_8);
                }
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(statusCode, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            jwksServer.start();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not start the test JWKS endpoint.", exception);
        }
    }

    @Test
    void acceptsValidSignatureIssuerAudienceAndPermission() throws Exception {
        mvc.perform(get("/api/test/security-probe")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(ISSUER, "ecommerce-api", List.of("test-probe:read"), "ecommerce.api")))
                .andExpect(status().isOk());
    }

    @Test
    void shopRoutesVerifyDelegatedOwnersKeepOwnershipScopedAndReconcileLifecycle() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String delegated = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:read", "shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        String registryRead = "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop-admin:read"), "ecommerce.api");
        String ownerRead =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop:read"), "ecommerce.api", owner.toString());
        String otherOwnerRead = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("shop:read"),
                        "ecommerce.api",
                        UUID.randomUUID().toString());
        String slug = "shop-it-" + UUID.randomUUID();

        mvc.perform(post("/api/admin/shops")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(ISSUER, "ecommerce-api", List.of("shop-admin:write"), "ecommerce.api"))
                        .contentType("application/json")
                        .content(shopRequest(owner, slug)))
                .andExpect(status().isForbidden());
        long beforeMissingReadPermission = ownerVerificationRequests.get();
        String missingIdentityRead = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        mvc.perform(post("/api/admin/shops")
                        .header("Authorization", missingIdentityRead)
                        .contentType("application/json")
                        .content(shopRequest(owner, slug + "-missing-read")))
                .andExpect(status().isForbidden());
        assertThat(ownerVerificationRequests.get()).isEqualTo(beforeMissingReadPermission);
        mvc.perform(get("/api/admin/shops").header("Authorization", registryRead))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));

        for (String mode : List.of("missing", "disabled", "wrongRole")) {
            ownerResponseMode = mode;
            UUID ineligible = UUID.randomUUID();
            String ineligibleSlug = slug + "-" + mode.toLowerCase(java.util.Locale.ROOT);
            mvc.perform(post("/api/admin/shops")
                            .header("Authorization", delegated)
                            .contentType("application/json")
                            .content(shopRequest(ineligible, ineligibleSlug)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SHOP_OWNER_NOT_ELIGIBLE"));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, ineligibleSlug))
                    .isZero();
        }
        for (String mode : List.of("unavailable", "malformed", "oversized", "null", "missingFields", "wrongId")) {
            ownerResponseMode = mode;
            String unavailableSlug = slug + "-" + mode.toLowerCase(java.util.Locale.ROOT);
            mvc.perform(post("/api/admin/shops")
                            .header("Authorization", delegated)
                            .contentType("application/json")
                            .content(shopRequest(owner, unavailableSlug)))
                    .andExpect(result -> assertThat(result.getResponse().getStatus())
                            .as("owner response mode " + mode)
                            .isEqualTo(503))
                    .andExpect(jsonPath("$.code").value("SHOP_OWNER_VERIFICATION_UNAVAILABLE"));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, unavailableSlug))
                    .isZero();
        }
        for (var rejectedDelegation : List.of(
                new Object[] {"unauthorized", 401, "UNAUTHENTICATED", "Bearer"},
                new Object[] {"forbidden", 403, "FORBIDDEN", "Bearer error=\"insufficient_scope\""})) {
            String mode = (String) rejectedDelegation[0];
            int expectedStatus = (int) rejectedDelegation[1];
            String expectedCode = (String) rejectedDelegation[2];
            String expectedChallenge = (String) rejectedDelegation[3];
            ownerResponseMode = mode;
            String rejectedSlug = slug + "-" + mode;
            mvc.perform(post("/api/admin/shops")
                            .header("Authorization", delegated)
                            .contentType("application/json")
                            .content(shopRequest(owner, rejectedSlug)))
                    .andExpect(status().is(expectedStatus))
                    .andExpect(jsonPath("$.code").value(expectedCode))
                    .andExpect(header().string("WWW-Authenticate", expectedChallenge));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, rejectedSlug))
                    .isZero();
        }

        ownerResponseMode = "eligible";
        var created = mvc.perform(post("/api/admin/shops")
                        .header("Authorization", delegated)
                        .contentType("application/json")
                        .content(shopRequest(owner, slug)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.ownerId").value(owner.toString()))
                .andExpect(jsonPath("$.currency").value("VND"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        String id = jsonValue(created, "$.id");
        long verificationCalls = ownerVerificationRequests.get();
        mvc.perform(get("/api/shops").header("Authorization", ownerRead))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id));
        mvc.perform(get("/api/shops/{id}/access", id).header("Authorization", ownerRead))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        mvc.perform(get("/api/shops/{id}/access", id).header("Authorization", otherOwnerRead))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SHOP_NOT_FOUND"));
        assertThat(ownerVerificationRequests.get()).isEqualTo(verificationCalls);

        mvc.perform(put("/api/admin/shops/{id}", id)
                        .header("Authorization", delegated)
                        .contentType("application/json")
                        .content("{\"name\":\"Load Test Shop\",\"slug\":\"" + slug
                                + "\",\"description\":null,\"visibility\":\"PRIVATE\",\"expectedVersion\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
        assertThat(jdbc.queryForObject(
                        "SELECT updated_at = created_at FROM shops WHERE id = ?", Boolean.class, UUID.fromString(id)))
                .isTrue();
        mvc.perform(put("/api/admin/shops/{id}", id)
                        .header("Authorization", delegated)
                        .contentType("application/json")
                        .content("{\"name\":\"Changed Shop\",\"slug\":\"" + slug
                                + "\",\"description\":null,\"visibility\":\"PUBLIC\",\"expectedVersion\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        ownerResponseMode = "unavailable";
        mvc.perform(post("/api/admin/shops/{id}/activate", id)
                        .header("Authorization", delegated)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":1}"))
                .andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT status FROM shops WHERE id = ?", String.class, UUID.fromString(id)))
                .isEqualTo("PENDING");
        ownerResponseMode = "eligible";
        mvc.perform(post("/api/admin/shops/{id}/activate", id)
                        .header("Authorization", delegated)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.visibility").value("PUBLIC"))
                .andExpect(jsonPath("$.version").value(2));
        mvc.perform(post("/api/admin/shops/{id}/activate", id)
                        .header("Authorization", delegated)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHOP_STATE_CONFLICT"));

        String ownerWrite =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop:write"), "ecommerce.api", owner.toString());
        String strangerWrite = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("shop:write"),
                        "ecommerce.api",
                        UUID.randomUUID().toString());
        String ownerBody = "{\"name\":\"Owner Shop\",\"slug\":\"" + slug
                + "\",\"description\":null,\"visibility\":\"PRIVATE\",\"expectedVersion\":2}";
        mvc.perform(put("/api/shops/{id}", id)
                        .header("Authorization", ownerRead)
                        .contentType("application/json")
                        .content(ownerBody))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/shops/{id}", id)
                        .header("Authorization", strangerWrite)
                        .contentType("application/json")
                        .content(ownerBody))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SHOP_NOT_FOUND"));
        long callsBeforeUpdate = ownerVerificationRequests.get();
        ownerResponseMode = "unavailable";
        mvc.perform(put("/api/shops/{id}", id)
                        .header("Authorization", ownerWrite)
                        .contentType("application/json")
                        .content(ownerBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Owner Shop"))
                .andExpect(jsonPath("$.version").value(3));
        mvc.perform(put("/api/shops/{id}", id)
                        .header("Authorization", ownerWrite)
                        .contentType("application/json")
                        .content(ownerBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHOP_VERSION_CONFLICT"));
        assertThat(ownerVerificationRequests.get()).isEqualTo(callsBeforeUpdate);
        String currentBody = ownerBody.replace("\"expectedVersion\":2", "\"expectedVersion\":3");
        mvc.perform(put("/api/shops/{id}", id)
                        .header("Authorization", ownerWrite)
                        .contentType("application/json")
                        .content(currentBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.ownerId").value(owner.toString()))
                .andExpect(jsonPath("$.currency").value("VND"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(put("/api/shops/{id}", id)
                        .header("Authorization", ownerWrite)
                        .contentType("application/json")
                        .content(currentBody.replace(
                                "\"name\":", "\"ownerId\":\"" + UUID.randomUUID() + "\",\"name\":")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shopSearchUsesPostgresCasefoldAndOwnerCountsStayScopedAcrossMultipleShops() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        String delegated = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "shop-admin:read", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        String registryRead = "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop-admin:read"), "ecommerce.api");
        String ownerRead =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop:read"), "ecommerce.api", owner.toString());
        String strangerRead =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop:read"), "ecommerce.api", stranger.toString());
        String ownerSlug = "multi-owner-" + UUID.randomUUID();

        String firstId = createShop(delegated, owner, "Multi owner first", ownerSlug + "-one");
        String secondId = createShop(delegated, owner, "Multi owner second", ownerSlug + "-two");
        mvc.perform(get("/api/shops")
                        .queryParam("page", "0")
                        .queryParam("size", "1")
                        .header("Authorization", ownerRead))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(get("/api/shops").header("Authorization", strangerRead))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());

        String unauthorizedOwner =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of(), "ecommerce.api", owner.toString());
        mvc.perform(get("/api/shops").header("Authorization", unauthorizedOwner))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/shops")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/shops/{id}/access", firstId).header("Authorization", ownerRead))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/shops/{id}/access", firstId).header("Authorization", strangerRead))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/shops/{id}/access", UUID.randomUUID()).header("Authorization", ownerRead))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/shops/{id}/access", firstId)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/shops/{id}/access", firstId).header("Authorization", unauthorizedOwner))
                .andExpect(status().isForbidden());

        UUID searchOwner = UUID.randomUUID();
        String unicodeSlug = "slug-" + UUID.randomUUID();
        String unicodeId = createShop(delegated, searchOwner, "Straße " + unicodeSlug, unicodeSlug);
        for (String query : List.of("Straße " + unicodeSlug, "STRASSE " + unicodeSlug)) {
            mvc.perform(get("/api/admin/shops").queryParam("q", query).header("Authorization", registryRead))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(unicodeId));
        }

        String accentToken = UUID.randomUUID().toString();
        String accentName = "Café " + accentToken;
        String accentSlug = "slug-" + UUID.randomUUID();
        String accentId = createShop(delegated, searchOwner, accentName, accentSlug);
        for (String query : List.of("Café " + accentToken, "Cafe\u0301 " + accentToken, "CAFÉ " + accentToken)) {
            mvc.perform(get("/api/admin/shops").queryParam("q", query).header("Authorization", registryRead))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(accentId));
        }
        mvc.perform(get("/api/admin/shops")
                        .queryParam("q", "Cafe " + accentToken)
                        .header("Authorization", registryRead))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        assertThat(secondId).isNotEqualTo(firstId);
    }

    @Test
    void shopSqlGuardRejectsIdentityChangesAndRollsBackEarlierAllowedUpdates() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID otherOwner = UUID.randomUUID();
        String delegated = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        UUID id = UUID.fromString(createShop(delegated, owner, "Immutable fixture", "immutable-" + UUID.randomUUID()));

        assertThatThrownBy(() -> jdbc.update("UPDATE shops SET id = ? WHERE id = ?", UUID.randomUUID(), id))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE shops SET owner_id = ? WHERE id = ?", otherOwner, id))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE shops SET currency = 'USD' WHERE id = ?", id))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE shops SET created_at = created_at + INTERVAL '1 second' WHERE id = ?", id))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE shops SET created_by = ? WHERE id = ?", UUID.randomUUID(), id))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);

        jdbc.update(
                "UPDATE shops SET id = id, owner_id = owner_id, currency = currency, created_at = created_at, created_by = created_by WHERE id = ?",
                id);
        jdbc.update("UPDATE shops SET name = 'Allowed SQL update' WHERE id = ?", id);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> transaction.execute(status -> {
                    jdbc.update("UPDATE shops SET name = 'Must be rolled back' WHERE id = ?", id);
                    jdbc.update("UPDATE shops SET owner_id = ? WHERE id = ?", otherOwner, id);
                    return null;
                }))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(jdbc.queryForObject("SELECT name FROM shops WHERE id = ?", String.class, id))
                .isEqualTo("Allowed SQL update");
    }

    @Test
    void concurrentCreateSlugRaceHasExactlyOneWinner() throws Exception {
        int concurrent = 2;
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String write = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        String slug = "slug-race-" + UUID.randomUUID();
        ownerVerificationRequests.set(0);
        ownerRequestsReached = new CountDownLatch(concurrent);
        ownerRequestsRelease = new CountDownLatch(1);
        ExecutorService callers = Executors.newFixedThreadPool(concurrent);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
            for (int index = 0; index < concurrent; index++) {
                results.add(callers.submit(() -> {
                    start.await();

                    return mvc.perform(post("/api/admin/shops")
                                    .header("Authorization", write)
                                    .contentType("application/json")
                                    .content(shopRequest(owner, slug)))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            start.countDown();
            assertThat(ownerRequestsReached.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(ownerVerificationRequests.get()).isEqualTo(concurrent);
            ownerRequestsRelease.countDown();
            assertThat(results.stream()
                            .map(future -> {
                                try {
                                    return future.get(5, TimeUnit.SECONDS);
                                } catch (Exception exception) {
                                    throw new AssertionError(exception);
                                }
                            })
                            .toList())
                    .containsExactlyInAnyOrder(201, 409);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, slug))
                    .isEqualTo(1);
        } finally {
            ownerRequestsRelease.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    void noOpUpdateQueuedBehindAConcurrentChangeConflictsOnItsOldVersion() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String write = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        String slug = "race-" + UUID.randomUUID();
        String id = createShop(write, owner, "Race original", slug);
        ExecutorService callers = Executors.newFixedThreadPool(2);
        try (Connection lock = dataSource.getConnection()) {
            lock.setAutoCommit(false);
            try (PreparedStatement statement = lock.prepareStatement("SELECT id FROM shops WHERE id = ? FOR UPDATE")) {
                statement.setObject(1, UUID.fromString(id));
                try (ResultSet ignored = statement.executeQuery()) {
                    assertThat(ignored.next()).isTrue();
                }
            }
            var realUpdate = callers.submit(() -> mvc.perform(put("/api/admin/shops/{id}", id)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"name\":\"Race changed\",\"slug\":\"" + slug
                                    + "\",\"description\":null,\"visibility\":\"PRIVATE\",\"expectedVersion\":0}"))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            awaitShopLockWaiters(1);
            var noOp = callers.submit(() -> mvc.perform(put("/api/admin/shops/{id}", id)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"name\":\"Race original\",\"slug\":\"" + slug
                                    + "\",\"description\":null,\"visibility\":\"PRIVATE\",\"expectedVersion\":0}"))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            awaitShopLockWaiters(2);
            lock.commit();

            assertThat(realUpdate.get(5, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(noOp.get(5, TimeUnit.SECONDS)).isEqualTo(409);
        } finally {
            callers.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT name FROM shops WHERE id = ?", String.class, UUID.fromString(id)))
                .isEqualTo("Race changed");
        assertThat(jdbc.queryForObject("SELECT version FROM shops WHERE id = ?", Long.class, UUID.fromString(id)))
                .isEqualTo(1L);
    }

    private void awaitShopLockWaiters(int minimum) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer waiters = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                            + "AND wait_event_type = 'Lock' AND query ~* "
                            + "'from[[:space:]]+(\"?([[:alnum:]_]+)\"?[.])?\"?shops\"?[[:space:]]+where[[:space:]]+(\"?([[:alnum:]_]+)\"?[.]){0,2}\"?id\"?[[:space:]]*='",
                    Integer.class);
            if (waiters != null && waiters >= minimum) return;
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("Shop update requests did not reach the PostgreSQL row lock.");
    }

    private String createShop(String authorization, UUID owner, String name, String slug) throws Exception {
        var created = mvc.perform(post("/api/admin/shops")
                        .header("Authorization", authorization)
                        .contentType("application/json")
                        .content("{\"ownerId\":\"" + owner + "\",\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonValue(created, "$.id");
    }

    @Test
    void shopOwnerVerificationAdmissionIsBoundedAndDoesNotHoldDatabaseConnections() throws Exception {
        int concurrent = 16;
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String write = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        ExecutorService callers = Executors.newFixedThreadPool(concurrent + 1);
        CountDownLatch start = new CountDownLatch(1);
        List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
        try {
            List<String> pendingShopIds = new java.util.ArrayList<>();
            for (int index = 0; index < concurrent / 2; index++) {
                pendingShopIds.add(createShop(
                        write, owner, "Pending activation fixture " + index, "shop-activate-" + UUID.randomUUID()));
            }
            ownerVerificationRequests.set(0);
            ownerRequestsReached = new CountDownLatch(concurrent);
            ownerRequestsRelease = new CountDownLatch(1);
            for (int index = 0; index < concurrent; index++) {
                int requestIndex = index;
                String slug = "shop-load-" + UUID.randomUUID();
                results.add(callers.submit(() -> {
                    start.await();
                    int code = requestIndex < concurrent / 2
                            ? mvc.perform(post("/api/admin/shops")
                                            .header("Authorization", write)
                                            .contentType("application/json")
                                            .content(shopRequest(owner, slug)))
                                    .andReturn()
                                    .getResponse()
                                    .getStatus()
                            : mvc.perform(post(
                                                    "/api/admin/shops/{id}/activate",
                                                    pendingShopIds.get(requestIndex - concurrent / 2))
                                            .header("Authorization", write)
                                            .contentType("application/json")
                                            .content("{\"expectedVersion\":0}"))
                                    .andReturn()
                                    .getResponse()
                                    .getStatus();
                    return code;
                }));
            }
            start.countDown();
            assertThat(ownerRequestsReached.await(4, TimeUnit.SECONDS)).isTrue();
            assertThat(ownerVerificationRequests.get()).isEqualTo(concurrent);
            mvc.perform(post("/api/admin/shops")
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content(shopRequest(owner, "shop-overflow-" + UUID.randomUUID())))
                    .andExpect(status().isServiceUnavailable());
            assertThat(dataSource
                            .unwrap(com.zaxxer.hikari.HikariDataSource.class)
                            .getHikariPoolMXBean()
                            .getActiveConnections())
                    .isZero();
            String read = "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop-admin:read"), "ecommerce.api");
            mvc.perform(get("/api/admin/shops").header("Authorization", read)).andExpect(status().isOk());
            mvc.perform(get("/api/admin/categories")
                            .header(
                                    "Authorization",
                                    "Bearer "
                                            + token(
                                                    ISSUER,
                                                    "ecommerce-api",
                                                    List.of("category:read"),
                                                    "ecommerce.api")))
                    .andExpect(status().isOk());
            mvc.perform(get("/api/admin/brands")
                            .header(
                                    "Authorization",
                                    "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:read"), "ecommerce.api")))
                    .andExpect(status().isOk());
            mvc.perform(get("/api/admin/variant-options")
                            .header(
                                    "Authorization",
                                    "Bearer "
                                            + token(
                                                    ISSUER,
                                                    "ecommerce-api",
                                                    List.of("variant-option:read"),
                                                    "ecommerce.api")))
                    .andExpect(status().isOk());
            ownerRequestsRelease.countDown();
            List<Integer> outcomeStatuses = results.stream()
                    .map(future -> {
                        try {
                            return future.get(5, TimeUnit.SECONDS);
                        } catch (Exception exception) {
                            throw new AssertionError(exception);
                        }
                    })
                    .toList();
            assertThat(outcomeStatuses.stream()
                            .filter(statusCode -> statusCode == 201)
                            .count())
                    .as("mixed create and activation responses " + outcomeStatuses)
                    .isEqualTo(concurrent / 2);
            assertThat(outcomeStatuses.stream()
                            .filter(statusCode -> statusCode == 200)
                            .count())
                    .isEqualTo(concurrent / 2);
            assertThat(outcomeStatuses).doesNotContain(503);
        } finally {
            ownerRequestsRelease.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    void ownerVerificationTimeoutMakesNoWriteAndTheBudgetRecoversWithoutRestart() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String write = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        CountDownLatch reached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ownerRequestsReached = reached;
        ownerRequestsRelease = release;
        String timeoutSlug = "shop-timeout-" + UUID.randomUUID();
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            var timedOut = caller.submit(() -> mvc.perform(post("/api/admin/shops")
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content(shopRequest(owner, timeoutSlug)))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            assertThat(reached.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, timeoutSlug))
                    .isZero();
            assertThat(timedOut.get(7, TimeUnit.SECONDS)).isEqualTo(503);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, timeoutSlug))
                    .isZero();
            release.countDown();
            ownerRequestsRelease = null;
            ownerRequestsReached = null;
            String recoveredSlug = "shop-recovered-" + UUID.randomUUID();
            mvc.perform(post("/api/admin/shops")
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content(shopRequest(owner, recoveredSlug)))
                    .andExpect(status().isCreated());
        } finally {
            release.countDown();
            caller.shutdownNow();
        }
    }

    @Test
    void stalledIdentityBodiesDoNotWriteCreateOrActivationAndBothRecover() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String write = "Bearer "
                + token(
                        ISSUER,
                        List.of("ecommerce-api", "identity-api"),
                        List.of("shop-admin:write", "administrator:read"),
                        "ecommerce.api identity.admin",
                        actor.toString());
        ownerResponseMode = "bodyStall";
        CountDownLatch createReached = new CountDownLatch(1);
        CountDownLatch createRelease = new CountDownLatch(1);
        ownerRequestsReached = createReached;
        ownerRequestsRelease = createRelease;
        String stalledSlug = "shop-body-stall-" + UUID.randomUUID();
        ExecutorService caller = Executors.newSingleThreadExecutor();
        String pendingId = null;
        try {
            var create = caller.submit(() -> mvc.perform(post("/api/admin/shops")
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content(shopRequest(owner, stalledSlug)))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            assertThat(createReached.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(create.get(7, TimeUnit.SECONDS)).isEqualTo(503);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = ?", Long.class, stalledSlug))
                    .isZero();
        } finally {
            createRelease.countDown();
            caller.shutdownNow();
        }

        ownerResponseMode = "eligible";
        ownerRequestsReached = null;
        ownerRequestsRelease = null;
        pendingId = createShop(write, owner, "Body stall activation", "activate-stall-" + UUID.randomUUID());
        ownerResponseMode = "bodyStall";
        CountDownLatch activateReached = new CountDownLatch(1);
        CountDownLatch activateRelease = new CountDownLatch(1);
        ownerRequestsReached = activateReached;
        ownerRequestsRelease = activateRelease;
        ExecutorService activateCaller = Executors.newSingleThreadExecutor();
        try {
            String activationId = pendingId;
            var activate = activateCaller.submit(() -> mvc.perform(post("/api/admin/shops/{id}/activate", activationId)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"expectedVersion\":0}"))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            assertThat(activateReached.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(activate.get(7, TimeUnit.SECONDS)).isEqualTo(503);
            assertThat(jdbc.queryForObject(
                            "SELECT status FROM shops WHERE id = ?", String.class, UUID.fromString(pendingId)))
                    .isEqualTo("PENDING");
            assertThat(jdbc.queryForObject(
                            "SELECT version FROM shops WHERE id = ?", Long.class, UUID.fromString(pendingId)))
                    .isZero();
        } finally {
            activateRelease.countDown();
            activateCaller.shutdownNow();
            ownerResponseMode = "eligible";
            ownerRequestsReached = null;
            ownerRequestsRelease = null;
        }
        mvc.perform(post("/api/admin/shops/{id}/activate", pendingId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"expectedVersion\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    private static String shopRequest(UUID owner, String slug) {
        return "{\"ownerId\":\"" + owner + "\",\"name\":\"Load Test Shop\",\"slug\":\"" + slug + "\"}";
    }

    @Test
    void scopesAndRolesDoNotReplacePermission() throws Exception {
        mvc.perform(get("/api/test/security-probe")
                        .header(
                                "Authorization",
                                "Bearer " + token(ISSUER, "ecommerce-api", List.of(), "ecommerce.api")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.detail").isString());
    }

    @Test
    void categoryApiRequiresBothEcommerceScopeAndExactPermission() throws Exception {
        mvc.perform(get("/api/admin/categories")
                        .header(
                                "Authorization",
                                "Bearer " + token(ISSUER, "ecommerce-api", List.of("category:read"), "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));

        mvc.perform(get("/api/admin/categories")
                        .header(
                                "Authorization",
                                "Bearer " + token(ISSUER, "ecommerce-api", List.of("category:read"), "identity.admin")))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/admin/categories")
                        .header(
                                "Authorization",
                                "Bearer " + token(ISSUER, "ecommerce-api", List.of(), "ecommerce.api")))
                .andExpect(status().isForbidden());
    }

    @Test
    void catalogLookupRequiresItsOwnPermissionAndThenCurrentShopOwnership() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID shopId = UUID.randomUUID();
        String shopRead =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop:read"), "ecommerce.api", actor.toString());
        String lookupRead = "Bearer "
                + token(ISSUER, "ecommerce-api", List.of("catalog-lookup:read"), "ecommerce.api", actor.toString());

        for (String route :
                List.of("/api/shops/" + shopId + "/catalog/categories", "/api/shops/" + shopId + "/catalog/brands")) {
            mvc.perform(get(route).header("Authorization", shopRead)).andExpect(status().isForbidden());
            mvc.perform(get(route).header("Authorization", lookupRead)).andExpect(status().isNotFound());
            mvc.perform(get(route)
                            .header(
                                    "Authorization",
                                    "Bearer "
                                            + token(
                                                    ISSUER,
                                                    "ecommerce-api",
                                                    List.of("catalog-lookup:read"),
                                                    "identity.admin",
                                                    actor.toString())))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void orderCapabilitiesDoNotImplyEachOtherOrFollowCreate() throws Exception {
        for (String permission : List.of(
                "after-sales:read",
                "after-sales:write",
                "order:read",
                "order:write",
                "order:create",
                "inventory:read")) {
            String auth = "Bearer "
                    + token(
                            ISSUER,
                            "ecommerce-api",
                            List.of(permission),
                            "ecommerce.api",
                            UUID.randomUUID().toString());
            var result = mvc.perform(get("/api/workspaces").header("Authorization", auth))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(jsonValue(result, "$.orderRead")).isEqualTo(Boolean.toString(permission.equals("order:read")));
            assertThat(jsonValue(result, "$.afterSalesRead"))
                    .isEqualTo(Boolean.toString(permission.equals("after-sales:read")));
            assertThat(jsonValue(result, "$.afterSalesWrite"))
                    .isEqualTo(Boolean.toString(permission.equals("after-sales:write")));
            assertThat(jsonValue(result, "$.orderWrite")).isEqualTo(Boolean.toString(permission.equals("order:write")));
        }
    }

    @Test
    void inventoryPermissionsAreIndependentOfProductAndShopRead() throws Exception {
        UUID owner = UUID.randomUUID();
        String list = "/api/shops/" + insertProductShop(owner, "inv-" + UUID.randomUUID()) + "/inventory";
        String path = list + "/" + UUID.randomUUID() + "/adjustments";
        for (int mask = 0; mask < 4; mask++) {
            var perms = new java.util.ArrayList<>(List.of("product:read", "product:write"));
            boolean read = (mask & 1) != 0;
            boolean write = (mask & 2) != 0;
            if (read) perms.add("inventory:read");
            if (write) perms.add("inventory:write");
            String auth = "Bearer " + token(ISSUER, "ecommerce-api", perms, "ecommerce.api", owner.toString());
            var result = mvc.perform(get("/api/workspaces").header("Authorization", auth))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(jsonValue(result, "$.inventoryRead")).isEqualTo(Boolean.toString(read));
            assertThat(jsonValue(result, "$.inventoryWrite")).isEqualTo(Boolean.toString(write));
            mvc.perform(get(list).header("Authorization", auth))
                    .andExpect(read ? status().isOk() : status().isForbidden());
            mvc.perform(get(path).header("Authorization", auth))
                    .andExpect(read ? status().isNotFound() : status().isForbidden());
            mvc.perform(post(path)
                            .header("Authorization", auth)
                            .contentType("application/json")
                            .content("""
                    {"adjustmentId":"%s","delta":1,"reason":"RESTOCK","expectedVersion":0}
                    """.formatted(UUID.randomUUID())))
                    .andExpect(write ? status().isNotFound() : status().isForbidden());
        }
    }

    @Test
    void productCapabilitiesAreIndependentAndProductRoutesRemainShopScoped() throws Exception {
        for (int mask = 0; mask < 8; mask++) {
            List<String> permissions = new java.util.ArrayList<>();
            if ((mask & 1) != 0) permissions.add("product:read");
            if ((mask & 2) != 0) permissions.add("product:write");
            if ((mask & 4) != 0) permissions.add("catalog-lookup:read");
            var result = mvc.perform(get("/api/workspaces")
                            .header(
                                    "Authorization",
                                    "Bearer " + token(ISSUER, "ecommerce-api", permissions, "ecommerce.api")))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(jsonValue(result, "$.productRead")).isEqualTo(Boolean.toString((mask & 1) != 0));
            assertThat(jsonValue(result, "$.productWrite")).isEqualTo(Boolean.toString((mask & 2) != 0));
            assertThat(jsonValue(result, "$.catalogLookupRead")).isEqualTo(Boolean.toString((mask & 4) != 0));
        }

        UUID owner = UUID.randomUUID();
        UUID otherOwner = UUID.randomUUID();
        UUID shopA = insertProductShop(owner, "product-a-" + UUID.randomUUID());
        UUID shopB = insertProductShop(owner, "product-b-" + UUID.randomUUID());
        UUID foreignShop = insertProductShop(otherOwner, "product-foreign-" + UUID.randomUUID());
        UUID category = categories
                .create(
                        new CategoryCreateRequest(
                                "Product Security " + UUID.randomUUID(),
                                null,
                                null,
                                null,
                                null,
                                Status.ACTIVE,
                                Visibility.PRIVATE),
                        owner)
                .id();
        String write =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("product:write"), "ecommerce.api", owner.toString());
        var created = mvc.perform(post("/api/shops/" + shopA + "/products")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Security Product\",\"slug\":\"security-product\",\"categoryId\":\""
                                + category + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        String productId = jsonValue(created, "$.id");

        String read =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("product:read"), "ecommerce.api", owner.toString());
        mvc.perform(get("/api/shops/" + shopA + "/products").header("Authorization", read))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.content[0].id").value(productId));
        mvc.perform(get("/api/shops/" + shopA + "/products/" + productId).header("Authorization", read))
                .andExpect(status().isOk());
        mvc.perform(get("/api/shops/" + shopB + "/products/" + productId).header("Authorization", read))
                .andExpect(status().isNotFound());

        String foreignRead = "Bearer "
                + token(ISSUER, "ecommerce-api", List.of("product:read"), "ecommerce.api", otherOwner.toString());
        mvc.perform(get("/api/shops/" + shopA + "/products/" + productId).header("Authorization", foreignRead))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/shops/" + foreignShop + "/products").header("Authorization", foreignRead))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        mvc.perform(get("/api/shops/" + shopA + "/products").header("Authorization", write))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/shops/" + shopA + "/products/slug-suggestion?name=Security")
                        .header("Authorization", write))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("security"));
        mvc.perform(post("/api/shops/" + shopA + "/products")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Duplicate slug\",\"slug\":\"security-product\",\"categoryId\":\""
                                + category + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_SLUG_CONFLICT"));
        mvc.perform(put("/api/shops/" + shopA + "/products/" + productId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Stale update\",\"slug\":\"security-product\",\"categoryId\":\"" + category
                                + "\",\"expectedVersion\":99}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_VERSION_CONFLICT"));
        Long productsBeforeInvalidRequest =
                jdbc.queryForObject("SELECT count(*) FROM products WHERE shop_id = ?", Long.class, shopA);
        mvc.perform(post("/api/shops/" + shopA + "/products")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"\",\"slug\":\"invalid\",\"categoryId\":\"" + category + "\"}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM products WHERE shop_id = ?", Long.class, shopA))
                .isEqualTo(productsBeforeInvalidRequest);
        String shopRead =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("shop:read"), "ecommerce.api", owner.toString());
        mvc.perform(get("/api/shops/" + shopA + "/products").header("Authorization", shopRead))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/shops/" + shopA + "/catalog/categories").header("Authorization", shopRead))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/shops/" + shopA + "/products?sortBy=unknown").header("Authorization", read))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        mvc.perform(get("/api/shops/" + shopA + "/products")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(
                                                ISSUER,
                                                "ecommerce-api",
                                                List.of("product:read"),
                                                "identity.admin",
                                                owner.toString())))
                .andExpect(status().isForbidden());
    }

    @Test
    void skuAndLookupRoutesUseIndependentPermissionsBeforeTheGenericShopRules() throws Exception {
        UUID shopId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        String productRead = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("product:read"),
                        "ecommerce.api",
                        UUID.randomUUID().toString());
        String productWrite = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("product:write"),
                        "ecommerce.api",
                        UUID.randomUUID().toString());
        String lookupRead = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("catalog-lookup:read"),
                        "ecommerce.api",
                        UUID.randomUUID().toString());
        String skuList = "/api/shops/" + shopId + "/products/" + productId + "/skus";
        String skuBatch = skuList + "/batch";
        String combinationLookup = skuList + "/combinations/lookup";
        String lookup = "/api/shops/" + shopId + "/catalog/variant-options";
        String exactCode = "/api/shops/" + shopId + "/skus/by-code?code=SKU-1";

        mvc.perform(get(skuList).header("Authorization", productRead)).andExpect(status().isNotFound());
        mvc.perform(get(skuList).header("Authorization", productWrite)).andExpect(status().isForbidden());
        mvc.perform(post(skuBatch).header("Authorization", productWrite)).andExpect(status().isBadRequest());
        mvc.perform(post(skuBatch).header("Authorization", productRead)).andExpect(status().isForbidden());
        mvc.perform(post(combinationLookup)
                        .header("Authorization", productRead)
                        .contentType("application/json")
                        .content("{\"combinationKeys\":[\"option=value\"]}"))
                .andExpect(status().isNotFound());
        mvc.perform(post(combinationLookup)
                        .header("Authorization", productWrite)
                        .contentType("application/json")
                        .content("{\"combinationKeys\":[\"option=value\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(lookup).header("Authorization", lookupRead)).andExpect(status().isNotFound());
        mvc.perform(get(lookup).header("Authorization", productRead)).andExpect(status().isForbidden());
        mvc.perform(get(exactCode).header("Authorization", productRead)).andExpect(status().isNotFound());
        mvc.perform(get(exactCode).header("Authorization", lookupRead)).andExpect(status().isForbidden());
    }

    private UUID insertProductShop(UUID owner, String slug) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO shops (id, owner_id, name, slug, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                owner,
                "Product Security Shop",
                slug,
                now,
                owner,
                now,
                owner);
        return id;
    }

    @Test
    void categoryLockTimeoutReturns503AndAWriteAfterLockReleaseSucceeds() throws Exception {
        UUID actor = UUID.randomUUID();
        String authorization = "Bearer "
                + token(ISSUER, "ecommerce-api", List.of("category:write"), "ecommerce.api", actor.toString());
        var before = jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbc.queryForObject(
                    "SELECT singleton_id FROM category_structure_state WHERE singleton_id = 1 FOR UPDATE",
                    Integer.class);
            try (var pool = Executors.newSingleThreadExecutor()) {
                var blockedWrite = pool.submit(() -> mvc.perform(post("/api/admin/categories")
                                .header("Authorization", authorization)
                                .contentType("application/json")
                                .content("{\"name\":\"Contended category\"}"))
                        .andReturn());
                try {
                    var result = blockedWrite.get(5, TimeUnit.SECONDS);
                    assertThat(result.getResponse().getStatus()).isEqualTo(503);
                    assertThat(result.getResponse().getContentAsString()).contains("WRITE_CONTENTION");
                } catch (Exception exception) {
                    throw new IllegalStateException("The lock-timeout HTTP request did not complete.", exception);
                }
            }
        });

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isEqualTo(before);
        mvc.perform(post("/api/admin/categories")
                        .header("Authorization", authorization)
                        .contentType("application/json")
                        .content("{\"name\":\"After contention\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void brandRoutesRequireExactAudienceScopedPermissions() throws Exception {
        String read = "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:read"), "ecommerce.api");
        String wrongPermission = "Bearer " + token(ISSUER, "ecommerce-api", List.of("category:read"), "ecommerce.api");
        String wrongScope = "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:read"), "identity.admin");
        mvc.perform(get("/api/admin/brands").header("Authorization", read))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/api/admin/brands").header("Authorization", wrongPermission))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/brands").header("Authorization", wrongScope))
                .andExpect(status().isForbidden());

        String actor = UUID.randomUUID().toString();
        String write = "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:write"), "ecommerce.api", actor);
        String name = "Authorization Brand " + UUID.randomUUID();
        var created = mvc.perform(post("/api/admin/brands")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name
                                + "\",\"id\":\"00000000-0000-0000-0000-000000000001\",\"version\":99"
                                + ",\"createdBy\":\"00000000-0000-0000-0000-000000000002\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.createdBy").value(actor))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        String id = jsonValue(created, "$.id");
        String slug = jsonValue(created, "$.slug");
        String version = jsonValue(created, "$.version");
        mvc.perform(put("/api/admin/brands/" + id)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name + "\",\"slug\":\"" + slug
                                + "\",\"description\":null,\"logoAction\":\"KEEP\","
                                + "\"status\":\"INACTIVE\",\"visibility\":\"PRIVATE\","
                                + "\"expectedVersion\":" + version + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.createdBy").value(actor));
        mvc.perform(delete("/api/admin/brands/" + id)
                        .param("expectedVersion", version)
                        .header("Authorization", write))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/brands/" + id)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Authorization Brand Updated\",\"slug\":\"" + slug
                                + "\",\"description\":null,\"logoAction\":\"KEEP\","
                                + "\"status\":\"INACTIVE\",\"visibility\":\"PRIVATE\","
                                + "\"expectedVersion\":" + version + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        mvc.perform(put("/api/admin/brands/" + id)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Authorization Brand Stale\",\"slug\":\"" + slug
                                + "\",\"description\":null,\"logoAction\":\"KEEP\","
                                + "\"status\":\"INACTIVE\",\"visibility\":\"PRIVATE\","
                                + "\"expectedVersion\":" + version + "}"))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("BRAND_VERSION_CONFLICT"));
        String delete = "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:delete"), "ecommerce.api");
        mvc.perform(delete("/api/admin/brands/" + id)
                        .param("expectedVersion", "1")
                        .header("Authorization", delete))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void brandApiMapsValidationMissingAndKnownUniqueConstraintsToNoStoreProblems() throws Exception {
        String write = "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:write"), "ecommerce.api");
        String read = "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:read"), "ecommerce.api");
        String name = "Unique Brand " + UUID.randomUUID();
        mvc.perform(post("/api/admin/brands")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name + "\",\"slug\":\"known-unique\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/admin/brands")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name.toUpperCase(java.util.Locale.ROOT)
                                + "\",\"slug\":\"different-slug\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("BRAND_NAME_CONFLICT"));
        mvc.perform(post("/api/admin/brands")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Another Brand\",\"slug\":\"known-unique\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BRAND_SLUG_CONFLICT"));
        mvc.perform(get("/api/admin/brands/" + UUID.randomUUID()).header("Authorization", read))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("BRAND_NOT_FOUND"));
        mvc.perform(get("/api/admin/brands/slug-suggestion").param("name", "  ").header("Authorization", read))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void variantOptionMutationsAllocateCodesAdvanceRootVersionAndReorderAtomically() throws Exception {
        String actor = UUID.randomUUID().toString();
        String write =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("variant-option:write"), "ecommerce.api", actor);
        String read =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("variant-option:read"), "ecommerce.api", actor);
        var created = mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Màu sắc\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("mau_sac"))
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.values").isArray())
                .andReturn();
        String optionId = jsonValue(created, "$.id");
        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Mau-Sac\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("mau_sac_1"));
        var otherOptionResult = mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Material\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String otherOptionId = jsonValue(otherOptionResult, "$.id");
        String foreignValueId = jsonValue(
                mvc.perform(post("/api/admin/variant-options/{id}/values", otherOptionId)
                                .header("Authorization", write)
                                .contentType("application/json")
                                .content("{\"name\":\"Đỏ đậm\",\"expectedVersion\":0}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.values[0].code").value("do_dam"))
                        .andReturn(),
                "$.values[0].id");
        String first = jsonValue(
                mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                                .header("Authorization", write)
                                .contentType("application/json")
                                .content("{\"name\":\"Đỏ đậm\",\"expectedVersion\":0}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.version").value(1))
                        .andExpect(jsonPath("$.values[0].code").value("do_dam"))
                        .andReturn(),
                "$.values[0].id");
        var secondResult = mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Do Dam\",\"expectedVersion\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.values[1].code").value("do_dam_1"))
                .andReturn();
        String second = jsonValue(secondResult, "$.values[1].id");
        mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Đỏ đậm\",\"expectedVersion\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VARIANT_VALUE_NAME_CONFLICT"));
        mvc.perform(get("/api/admin/variant-options/{id}", optionId).header("Authorization", read))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.values.length()").value(2));
        mvc.perform(put("/api/admin/variant-options/{id}/values/order", optionId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"orderedIds\":[\"" + second + "\",\"" + first + "\"],\"expectedVersion\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.values[0].id").value(second));
        mvc.perform(get("/api/admin/variant-options/{id}", optionId).header("Authorization", read))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.values[0].position").value(0))
                .andExpect(jsonPath("$.values[1].position").value(1));
        mvc.perform(put("/api/admin/variant-options/{optionId}/values/{valueId}", optionId, second)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Deep blue\",\"status\":\"ACTIVE\",\"expectedVersion\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(4))
                .andExpect(jsonPath("$.values[0].id").value(second))
                .andExpect(jsonPath("$.values[0].code").value("do_dam_1"))
                .andExpect(jsonPath("$.values[0].status").value("ACTIVE"));
        mvc.perform(put("/api/admin/variant-options/{optionId}/values/{valueId}", optionId, foreignValueId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Foreign\",\"status\":\"ACTIVE\",\"expectedVersion\":4}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("VARIANT_VALUE_NOT_FOUND"));
        mvc.perform(get("/api/admin/variant-options/{id}", optionId).header("Authorization", read))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(4));
        mvc.perform(put("/api/admin/variant-options/{id}", optionId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Màu sắc\",\"status\":\"ACTIVE\",\"expectedVersion\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(5))
                .andExpect(jsonPath("$.code").value("mau_sac"));
        mvc.perform(put("/api/admin/variant-options/{id}", optionId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Màu sắc\",\"status\":\"INACTIVE\",\"expectedVersion\":4}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VARIANT_OPTION_VERSION_CONFLICT"));
        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Invalid code\",\"code\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Explicit code\",\"code\":\"Invalid_Code\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/variant-options").param("q", "MAU_SAC").header("Authorization", read))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.content[0].values").doesNotExist());
        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"MA\\u0300U SA\\u0306\\u0301C\",\"code\":\"alternate_name\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VARIANT_OPTION_NAME_CONFLICT"));
        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Immutable attempt\",\"id\":\"00000000-0000-0000-0000-000000000001\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/variant-options")
                        .header(
                                "Authorization",
                                "Bearer " + token(ISSUER, "ecommerce-api", List.of("brand:read"), "ecommerce.api")))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyOneConcurrentMutationCanAdvanceAnOptionVersion() throws Exception {
        String actor = UUID.randomUUID().toString();
        String write =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("variant-option:write"), "ecommerce.api", actor);
        var created = mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Concurrent option " + UUID.randomUUID() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String optionId = jsonValue(created, "$.id");
        String name = jsonValue(created, "$.name");
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> concurrentNoOpUpdate(optionId, name, write, ready, start));
            var second = executor.submit(() -> concurrentNoOpUpdate(optionId, name, write, ready, start));
            org.assertj.core.api.Assertions.assertThat(ready.await(10, TimeUnit.SECONDS))
                    .isTrue();
            start.countDown();
            List<Integer> statuses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            org.assertj.core.api.Assertions.assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
        mvc.perform(get("/api/admin/variant-options/{id}", optionId)
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(
                                                ISSUER,
                                                "ecommerce-api",
                                                List.of("variant-option:read"),
                                                "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void variantOptionUpdatesRejectMissingOrNullStatusAndCodeRequiresAJsonString() throws Exception {
        String actor = UUID.randomUUID().toString();
        String write =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("variant-option:write"), "ecommerce.api", actor);
        var created = mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Strict request " + UUID.randomUUID() + "\",\"code\":\"strict_request\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String optionId = jsonValue(created, "$.id");
        var child = mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Strict child\",\"expectedVersion\":0}"))
                .andExpect(status().isCreated())
                .andReturn();
        String valueId = jsonValue(child, "$.values[0].id");

        for (String statusField : List.of("", ",\"status\":null")) {
            mvc.perform(put("/api/admin/variant-options/{id}", optionId)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"name\":\"Strict request\"" + statusField + ",\"expectedVersion\":1}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
            mvc.perform(put("/api/admin/variant-options/{optionId}/values/{valueId}", optionId, valueId)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"name\":\"Strict child\"" + statusField + ",\"expectedVersion\":1}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }

        for (String nonString : List.of("true", "17", "{}", "[]")) {
            mvc.perform(post("/api/admin/variant-options")
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"name\":\"Bad code " + UUID.randomUUID() + "\",\"code\":" + nonString + "}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                            .header("Authorization", write)
                            .contentType("application/json")
                            .content("{\"name\":\"Bad child " + UUID.randomUUID() + "\",\"code\":" + nonString
                                    + ",\"expectedVersion\":1}"))
                    .andExpect(status().isBadRequest());
        }

        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Exact explicit code\",\"code\":\"exact_code\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("exact_code"));
        mvc.perform(get("/api/admin/variant-options/{id}", optionId)
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(
                                                ISSUER,
                                                "ecommerce-api",
                                                List.of("variant-option:read"),
                                                "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void generatedCodeAllocationHandlesConcurrentCollisionAndSaturatedAggregateRollback() throws Exception {
        String actor = UUID.randomUUID().toString();
        String write =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("variant-option:write"), "ecommerce.api", actor);
        String sharedStem = " " + UUID.randomUUID();
        var first = concurrentResults(
                () -> createOptionResult("Cr\u00e8me-Color" + sharedStem, write),
                () -> createOptionResult("Creme_Color" + sharedStem, write));
        assertThat(first).extracting(result -> result.getResponse().getStatus()).containsExactlyInAnyOrder(201, 201);
        Set<String> allocated = new HashSet<>();
        for (var result : first) allocated.add(jsonValue(result, "$.code"));
        String expectedBase = "creme_color_" + sharedStem.trim().replace('-', '_');
        assertThat(allocated).containsExactlyInAnyOrder(expectedBase, expectedBase + "_1");

        String explicitSuffix = UUID.randomUUID().toString().replace('-', '_');
        String explicitCode = "explicit_race_" + explicitSuffix;
        var explicitRace = concurrentResults(
                () -> mvc.perform(post("/api/admin/variant-options")
                                .header("Authorization", write)
                                .contentType("application/json")
                                .content("{\"name\":\"Explicit claim " + explicitSuffix + "\",\"code\":\""
                                        + explicitCode + "\"}"))
                        .andReturn(),
                () -> createOptionResult("Explicit race " + explicitSuffix, write));
        var explicitResult = explicitRace.getFirst();
        var generatedResult = explicitRace.getLast();
        assertThat(explicitResult.getResponse().getStatus()).isIn(201, 409);
        assertThat(generatedResult.getResponse().getStatus()).isEqualTo(201);
        if (explicitResult.getResponse().getStatus() == 201) {
            assertThat(jsonValue(explicitResult, "$.code")).isEqualTo(explicitCode);
            assertThat(jsonValue(generatedResult, "$.code")).isEqualTo(explicitCode + "_1");
        } else {
            assertThat(jsonValue(generatedResult, "$.code")).isEqualTo(explicitCode);
        }

        var saturated = mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Saturated root " + UUID.randomUUID() + "\",\"code\":\"saturated_root\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String optionId = jsonValue(saturated, "$.id");
        UUID actorId = UUID.fromString(actor);
        Instant now = Instant.now();
        Timestamp timestamp = Timestamp.from(now);
        Timestamp rootUpdatedBefore = jdbc.queryForObject(
                "SELECT updated_at FROM variant_options WHERE id = ?", Timestamp.class, UUID.fromString(optionId));
        for (int i = 0; i <= 100; i++) {
            String code = i == 0 ? "saturated_value" : "saturated_value_" + i;
            jdbc.update(
                    "INSERT INTO variant_option_values(id, option_id, code, name, status, position, created_at, created_by, updated_at, updated_by) "
                            + "VALUES (?, ?, ?, ?, 'INACTIVE', ?, ?, ?, ?, ?)",
                    UUID.randomUUID(),
                    UUID.fromString(optionId),
                    code,
                    "Seed value " + i,
                    i,
                    timestamp,
                    actorId,
                    timestamp,
                    actorId);
        }
        UUID competingActor = UUID.randomUUID();
        String competingWrite = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("variant-option:write"),
                        "ecommerce.api",
                        competingActor.toString());
        mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                        .header("Authorization", competingWrite)
                        .contentType("application/json")
                        .content("{\"name\":\"Saturated value\",\"expectedVersion\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VARIANT_VALUE_CODE_CONFLICT"));
        mvc.perform(get("/api/admin/variant-options/{id}", optionId)
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(
                                                ISSUER,
                                                "ecommerce-api",
                                                List.of("variant-option:read"),
                                                "ecommerce.api")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.values.length()").value(101));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM variant_option_values WHERE option_id = ? AND (code = 'saturated_value' OR code LIKE 'saturated_value_%')",
                        Integer.class, UUID.fromString(optionId)))
                .isEqualTo(101);
        assertThat(jdbc.queryForObject(
                        "SELECT updated_at FROM variant_options WHERE id = ?",
                        Timestamp.class,
                        UUID.fromString(optionId)))
                .isEqualTo(rootUpdatedBefore);
        assertThat(jdbc.queryForObject(
                        "SELECT updated_by = ? FROM variant_options WHERE id = ?",
                        Boolean.class,
                        actorId,
                        UUID.fromString(optionId)))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM variant_option_values WHERE option_id = ? AND created_at = ? AND updated_at = ? AND created_by = ? AND updated_by = ?",
                        Integer.class,
                        UUID.fromString(optionId),
                        timestamp,
                        timestamp,
                        actorId,
                        actorId))
                .isEqualTo(101);
    }

    @Test
    void generatedCodeClaimantRollbackDoesNotReserveCandidateAndFoldedNameRaceHasOneWinner() throws Exception {
        String actor = UUID.randomUUID().toString();
        String write =
                "Bearer " + token(ISSUER, "ecommerce-api", List.of("variant-option:write"), "ecommerce.api", actor);
        String suffix = UUID.randomUUID().toString().replace('-', '_');
        String originalName = "Rollback claimant " + suffix;
        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"" + originalName + "\",\"code\":\"reserved_elsewhere\"}"))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"" + originalName + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VARIANT_OPTION_NAME_CONFLICT"));

        String duplicateName = "One folded winner " + UUID.randomUUID();
        var duplicates = concurrentResults(
                () -> createOptionResult(duplicateName, write),
                () -> createOptionResult(duplicateName.toUpperCase(java.util.Locale.ROOT), write));
        assertThat(duplicates)
                .extracting(result -> result.getResponse().getStatus())
                .containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM variant_options WHERE lower(name) = lower(?)",
                        Integer.class,
                        duplicateName))
                .isEqualTo(1);
    }

    @Test
    void allocatorResumesAfterConcurrentCodeClaimantCommitsOrRollsBack() throws Exception {
        assertConcurrentCandidateResolution(false);
        assertConcurrentCandidateResolution(true);
    }

    private void assertConcurrentCandidateResolution(boolean commitClaimant) throws Exception {
        String suffix = UUID.randomUUID().toString();
        String allocationName = (commitClaimant ? "Claim commit " : "Claim rollback ") + suffix;
        String claimantName = "Uncommitted explicit claimant " + suffix;
        String code = com.ecommerce.api.variantoption.domain.VariantOptionCodePolicy.candidates(allocationName, true)
                .getFirst();
        UUID claimantId = UUID.randomUUID();
        UUID claimantActor = UUID.randomUUID();
        String allocationActor = UUID.randomUUID().toString();
        String write = "Bearer "
                + token(ISSUER, "ecommerce-api", List.of("variant-option:write"), "ecommerce.api", allocationActor);
        var executor = Executors.newSingleThreadExecutor();
        try (Connection claimant = dataSource.getConnection()) {
            claimant.setAutoCommit(false);
            int claimantPid;
            try (var statement = claimant.createStatement();
                    ResultSet result = statement.executeQuery("SELECT pg_backend_pid()")) {
                result.next();
                claimantPid = result.getInt(1);
            }
            insertUncommittedOption(claimant, claimantId, claimantActor, code, claimantName);
            var allocation = executor.submit(() -> createOptionResult(allocationName, write));
            awaitAllocatorLock(claimantPid);
            if (commitClaimant) claimant.commit();
            else claimant.rollback();

            var response = allocation.get(20, TimeUnit.SECONDS);
            org.assertj.core.api.Assertions.assertThat(response.getResponse().getStatus())
                    .isEqualTo(201);
            String allocatedCode = jsonValue(response, "$.code");
            org.assertj.core.api.Assertions.assertThat(allocatedCode).isEqualTo(commitClaimant ? code + "_1" : code);

            int expectedRows = commitClaimant ? 2 : 1;
            org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM variant_options WHERE code IN (?, ?)",
                            Integer.class,
                            code,
                            code + "_1"))
                    .isEqualTo(expectedRows);
            org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM variant_options WHERE name = ? AND code = ?",
                            Integer.class,
                            allocationName,
                            allocatedCode))
                    .isEqualTo(1);
            org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM variant_options WHERE id = ?", Integer.class, claimantId))
                    .isEqualTo(commitClaimant ? 1 : 0);
        } finally {
            executor.shutdownNow();
        }
    }

    private static void insertUncommittedOption(Connection connection, UUID id, UUID actor, String code, String name)
            throws SQLException {
        Timestamp now = Timestamp.from(Instant.now());
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO variant_options(id, code, name, status, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, 'INACTIVE', 0, ?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, code);
            statement.setString(3, name);
            statement.setTimestamp(4, now);
            statement.setObject(5, actor);
            statement.setTimestamp(6, now);
            statement.setObject(7, actor);
            statement.executeUpdate();
        }
    }

    private void awaitAllocatorLock(int claimantPid) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < deadline) {
            Boolean waiting = jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE pid <> ? AND wait_event_type = 'Lock' "
                            + "AND query ~* 'insert[[:space:]]+into[[:space:]]+(\"?([[:alnum:]_]+)\"?[.])?"
                            + "\"?variant_options\"?[[:space:]]*[(]')",
                    Boolean.class,
                    claimantPid);
            if (Boolean.TRUE.equals(waiting)) return;
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("The feature allocator never waited on the uncommitted code claimant.");
    }

    @Test
    void childAndOrderingRacesCommitOneAggregateVersionAndLeaveNoPartialLoserWrites() throws Exception {
        UUID rootActor = UUID.randomUUID();
        UUID childActor = UUID.randomUUID();
        String rootWrite = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("variant-option:write"),
                        "ecommerce.api",
                        rootActor.toString());
        String childWrite = "Bearer "
                + token(
                        ISSUER,
                        "ecommerce-api",
                        List.of("variant-option:write"),
                        "ecommerce.api",
                        childActor.toString());
        String read = "Bearer "
                + token(ISSUER, "ecommerce-api", List.of("variant-option:read"), "ecommerce.api", rootActor.toString());
        String optionName = "Concurrent aggregate " + UUID.randomUUID();
        String optionId = jsonValue(createOptionResult(optionName, rootWrite), "$.id");
        addValueResult(optionId, "First value", 0, childWrite);
        addValueResult(optionId, "Second value", 1, childWrite);

        var childRace = concurrentResults(
                () -> addValueResult(optionId, "Child contender A", 2, childWrite),
                () -> addValueResult(optionId, "Child contender B", 2, childWrite));
        assertThat(childRace)
                .extracting(result -> result.getResponse().getStatus())
                .containsExactlyInAnyOrder(201, 409);
        assertAggregate(optionId, read, 3, 3);

        List<String> currentIds = valueIds(UUID.fromString(optionId));
        var addVsReorder = concurrentResults(
                () -> addValueResult(optionId, "Add against reorder", 3, childWrite),
                () -> reorderResult(optionId, reverse(currentIds), 3, childWrite));
        List<Integer> addReorderStatuses = addVsReorder.stream()
                .map(result -> result.getResponse().getStatus())
                .toList();
        assertThat(addReorderStatuses).contains(409).containsAnyOf(200, 201);
        assertThat(addReorderStatuses.stream().filter(status -> status != 409).count())
                .isEqualTo(1);
        boolean addWon =
                addVsReorder.stream().anyMatch(result -> result.getResponse().getStatus() == 201);
        assertAggregate(optionId, read, 4, addWon ? 4 : 3);

        List<String> reorderIds = valueIds(UUID.fromString(optionId));
        var reorderRace = concurrentResults(
                () -> reorderResult(optionId, reorderIds, 4, childWrite),
                () -> reorderResult(optionId, reverse(reorderIds), 4, childWrite));
        assertThat(reorderRace)
                .extracting(result -> result.getResponse().getStatus())
                .containsExactlyInAnyOrder(200, 409);
        assertAggregate(optionId, read, 5, addWon ? 4 : 3);

        List<String> finalIds = valueIds(UUID.fromString(optionId));
        String renamed = optionName + " updated";
        var rootVsChild = concurrentResults(
                () -> mvc.perform(put("/api/admin/variant-options/{id}", optionId)
                                .header("Authorization", rootWrite)
                                .contentType("application/json")
                                .content("{\"name\":\"" + renamed + "\",\"status\":\"ACTIVE\",\"expectedVersion\":5}"))
                        .andReturn(),
                () -> addValueResult(optionId, "Child against root", 5, childWrite));
        List<Integer> rootChildStatuses = rootVsChild.stream()
                .map(result -> result.getResponse().getStatus())
                .toList();
        assertThat(rootChildStatuses).contains(409).containsAnyOf(200, 201);
        assertThat(rootChildStatuses.stream().filter(status -> status != 409).count())
                .isEqualTo(1);
        boolean rootWon =
                rootVsChild.stream().anyMatch(result -> result.getResponse().getStatus() == 200);
        assertAggregate(optionId, read, 6, rootWon ? finalIds.size() : finalIds.size() + 1);
        assertThat(jdbc.queryForObject(
                        "SELECT updated_by = ? FROM variant_options WHERE id = ?",
                        Boolean.class,
                        rootWon ? rootActor : childActor,
                        UUID.fromString(optionId)))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT created_by = ? FROM variant_options WHERE id = ?",
                        Boolean.class,
                        rootActor,
                        UUID.fromString(optionId)))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM variant_option_values WHERE option_id = ? AND created_by = ?",
                        Integer.class,
                        UUID.fromString(optionId),
                        childActor))
                .isEqualTo(rootWon ? finalIds.size() : finalIds.size() + 1);
    }

    private org.springframework.test.web.servlet.MvcResult createOptionResult(String name, String bearer)
            throws Exception {
        return mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name + "\"}"))
                .andReturn();
    }

    private org.springframework.test.web.servlet.MvcResult addValueResult(
            String optionId, String name, long expectedVersion, String bearer) throws Exception {
        return mvc.perform(post("/api/admin/variant-options/{id}/values", optionId)
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name + "\",\"expectedVersion\":" + expectedVersion + "}"))
                .andReturn();
    }

    private org.springframework.test.web.servlet.MvcResult reorderResult(
            String optionId, List<String> ids, long expectedVersion, String bearer) throws Exception {
        String ordered = ids.stream().map(id -> "\"" + id + "\"").collect(java.util.stream.Collectors.joining(","));
        return mvc.perform(put("/api/admin/variant-options/{id}/values/order", optionId)
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"orderedIds\":[" + ordered + "],\"expectedVersion\":" + expectedVersion + "}"))
                .andReturn();
    }

    private void assertAggregate(String optionId, String bearer, long expectedVersion, int expectedValues)
            throws Exception {
        mvc.perform(get("/api/admin/variant-options/{id}", optionId).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(expectedVersion))
                .andExpect(jsonPath("$.values.length()").value(expectedValues));
    }

    private List<String> valueIds(UUID optionId) {
        return jdbc.query(
                "SELECT id::text FROM variant_option_values WHERE option_id = ? ORDER BY position, id",
                (rs, row) -> rs.getString(1),
                optionId);
    }

    private static List<String> reverse(List<String> values) {
        return java.util.stream.IntStream.range(0, values.size())
                .mapToObj(index -> values.get(values.size() - index - 1))
                .toList();
    }

    private static <T> List<T> concurrentResults(Callable<T> first, Callable<T> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            var left = executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test barrier timed out.");
                return first.call();
            });
            var right = executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test barrier timed out.");
                return second.call();
            });
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(left.get(20, TimeUnit.SECONDS), right.get(20, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private int concurrentNoOpUpdate(
            String optionId, String name, String bearer, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test start barrier timed out.");
        return mvc.perform(put("/api/admin/variant-options/{id}", optionId)
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"name\":\"" + name + "\",\"status\":\"INACTIVE\",\"expectedVersion\":0}"))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    @Test
    void slugSuggestionRejectsBlankOversizedAndMissingNamesAsNoStoreBadRequests() throws Exception {
        String bearer = "Bearer " + token(ISSUER, "ecommerce-api", List.of("category:read"), "ecommerce.api");
        mvc.perform(get("/api/admin/categories/slug-suggestion")
                        .param("name", "  ")
                        .header("Authorization", bearer))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].location").value("query"))
                .andExpect(jsonPath("$.errors[0].name").value("name"));

        mvc.perform(get("/api/admin/categories/slug-suggestion")
                        .param("name", "x".repeat(201))
                        .header("Authorization", bearer))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mvc.perform(get("/api/admin/categories/slug-suggestion").header("Authorization", bearer))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void structuralCommandsReturnRevisionAndNullableCategoryPayloads() throws Exception {
        String bearer = "Bearer " + token(ISSUER, "ecommerce-api", List.of("category:write"), "ecommerce.api");
        var first = mvc.perform(post("/api/admin/categories")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"name\":\"Contract root\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        String id = jsonValue(first, "$.id");
        var child = mvc.perform(post("/api/admin/categories")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"name\":\"Contract child\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String childId = jsonValue(child, "$.id");
        String childVersion = jsonValue(child, "$.version");
        String revision = jsonValue(child, "$.structureRevision");
        var moved = mvc.perform(post("/api/admin/categories/{id}/move", childId)
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"parentId\":\"" + id + "\",\"expectedVersion\":" + childVersion
                                + ",\"expectedStructureRevision\":" + revision + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.structureRevision").isNumber())
                .andExpect(jsonPath("$.category.id").value(childId))
                .andReturn();
        String movedRevision = jsonValue(moved, "$.structureRevision");
        mvc.perform(put("/api/admin/categories/sibling-order")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"parentId\":\"" + id + "\",\"orderedIds\":[\"" + childId
                                + "\"],\"expectedStructureRevision\":" + movedRevision + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.structureRevision").isNumber())
                .andExpect(jsonPath("$.category").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void rejectsWrongIssuerAudienceAndSessionCookie() throws Exception {
        mvc.perform(get("/api/test/security-probe")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(
                                                "https://other.test",
                                                "ecommerce-api",
                                                List.of("test-probe:read"),
                                                "ecommerce.api")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/test/security-probe")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(ISSUER, "identity-api", List.of("test-probe:read"), "identity.admin")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/test/security-probe").cookie(new jakarta.servlet.http.Cookie("JSESSIONID", "ignored")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test
    void securityFilterDeniesUnknownApiRoutesWithTheSameProblemContract() throws Exception {
        mvc.perform(get("/api/no-such-route")
                        .header(
                                "Authorization",
                                "Bearer "
                                        + token(ISSUER, "ecommerce-api", List.of("test-probe:read"), "ecommerce.api")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void validatesRequestBodiesAndReturnsSafeFieldErrors() throws Exception {
        String bearer = "Bearer " + token(ISSUER, "ecommerce-api", List.of("test-probe:read"), "ecommerce.api");
        mvc.perform(post("/api/test/validation-probe")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{\"name\":\"Warehouse\",\"code\":\"A1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Warehouse"));

        String invalidBody = "{\"name\":\"\",\"code\":\"this-value-is-way-too-long\"}";
        var invalid = mvc.perform(post("/api/test/validation-probe")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[*].pointer", containsInAnyOrder("/name", "/code")))
                .andReturn();
        org.assertj.core.api.Assertions.assertThat(invalid.getResponse().getContentAsString())
                .doesNotContain("this-value-is-way-too-long", "Warehouse", "rejectedValue", "SQL");

        var malformed = mvc.perform(post("/api/test/validation-probe")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andReturn();
        org.assertj.core.api.Assertions.assertThat(malformed.getResponse().getContentAsString())
                .doesNotContain("not-json", "JsonParseException", "SQL");
    }

    private String token(String issuer, String audience, List<String> permissions, String scope) {
        return token(issuer, audience, permissions, scope, UUID.randomUUID().toString());
    }

    private String token(String issuer, String audience, List<String> permissions, String scope, String subject) {
        return token(issuer, List.of(audience), permissions, scope, subject);
    }

    private String token(
            String issuer, List<String> audiences, List<String> permissions, String scope, String subject) {
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(signingKey)));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(subject)
                .audience(audiences)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("scope", scope)
                .claim("roles", List.of("SUPER_ADMIN"))
                .claim("permissions", permissions)
                .build();
        Jwt jwt = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256)
                        .keyId("ecommerce-it-key")
                        .build(),
                claims));
        return jwt.getTokenValue();
    }

    private static String jsonValue(org.springframework.test.web.servlet.MvcResult result, String expression)
            throws Exception {
        Object value = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), expression);
        return String.valueOf(value);
    }
}
