package com.ecommerce.api.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.util.concurrent.locks.LockSupport;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.adapter.web.support.SecurityProbeConfiguration;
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
    private static final String ISSUER = "https://identity.test";

    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    private static RSAKey signingKey;
    private static HttpServer jwksServer;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @AfterAll
    static void stopJwks() {
        jwksServer.stop(0);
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

        var recovered = mvc.perform(post("/api/admin/variant-options")
                        .header("Authorization", write)
                        .contentType("application/json")
                        .content("{\"name\":\"Rollback_claimant " + suffix + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("rollback_claimant_" + suffix))
                .andReturn();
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
                            + "AND query ILIKE '%INSERT INTO variant_options%')",
                    Boolean.class, claimantPid);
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
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(signingKey)));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(subject)
                .audience(List.of(audience))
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
