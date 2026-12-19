package com.ecommerce.backoffice;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.authorization.client.*;
import org.springframework.security.oauth2.server.authorization.settings.*;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.backoffice.shared.security.BrowserBoundaryFilter;
import com.nimbusds.jose.*;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.HttpServer;

@Testcontainers
public class BffFlowIT {
    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8.6.8");

    static {
        REDIS.addExposedPort(6379);
    }

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6");

    static Process identity;
    static ConfigurableApplicationContext bff;
    static HttpServer downstream;
    static String issuer, base;
    static int bffPort;
    static Path keys, identityLog;
    static final String SECRET = "bff-integration-test-client-secret-123";
    static final String USER = "bff.test", PASSWORD = "Bff-password-test-123!";
    static final String USER_B = "bff.second", PASSWORD_B = "Bff-second-password-123!";
    static java.util.concurrent.atomic.AtomicReference<Map<String, String>> received =
            new java.util.concurrent.atomic.AtomicReference<>();
    static java.util.concurrent.atomic.AtomicReference<String> receivedPath =
            new java.util.concurrent.atomic.AtomicReference<>();
    static java.util.concurrent.atomic.AtomicReference<String> receivedBody =
            new java.util.concurrent.atomic.AtomicReference<>();
    static HttpClient browser;
    static CookieManager cookies;
    static String[] settings;
    static final java.util.concurrent.atomic.AtomicReference<Instant> testNow =
            new java.util.concurrent.atomic.AtomicReference<>();

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TimeFixture {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        Clock controlledClock() {
            return new Clock() {
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                public Clock withZone(ZoneId zone) {
                    return this;
                }

                public Instant instant() {
                    return testNow.get() == null ? Instant.now() : testNow.get();
                }
            };
        }
    }

    @BeforeAll
    static void start() throws Exception {
        bffPort = Integer.getInteger("bff.fixture.port", port());
        base = "http://localhost:" + bffPort;
        issuer = "http://localhost:" + port();
        var key = new RSAKeyGenerator(2048)
                .keyID("bff-it-key")
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .generate();
        keys = Files.createTempFile("bff-it-key", ".json");
        Files.writeString(keys, new JWKSet(key).toString(false));
        identityLog = Path.of("target", "identity-it.log");
        var process = new ProcessBuilder(
                "java",
                "-Duser.timezone=UTC",
                "-jar",
                Path.of("../identity/target/identity-0.0.1-SNAPSHOT.jar")
                        .toAbsolutePath()
                        .toString());
        process.redirectErrorStream(true).redirectOutput(identityLog.toFile());
        var env = process.environment();
        env.put("IDENTITY_DB_URL", POSTGRES.getJdbcUrl());
        env.put("IDENTITY_DB_USERNAME", POSTGRES.getUsername());
        env.put("IDENTITY_DB_PASSWORD", POSTGRES.getPassword());
        env.put("IDENTITY_PORT", String.valueOf(URI.create(issuer).getPort()));
        env.put("IDENTITY_ISSUER", issuer);
        env.put("IDENTITY_JWK_SET_PATH", keys.toString());
        env.put("IDENTITY_ACTIVE_KEY_ID", "bff-it-key");
        identity = process.start();
        var http = HttpClient.newHttpClient();
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (true) {
            try {
                if (http.send(
                                        HttpRequest.newBuilder(URI.create(issuer + "/.well-known/openid-configuration"))
                                                .timeout(Duration.ofSeconds(2))
                                                .GET()
                                                .build(),
                                        HttpResponse.BodyHandlers.discarding())
                                .statusCode()
                        == 200) break;
            } catch (Exception ignored) {
            }
            if (!identity.isAlive() || System.nanoTime() > deadline)
                throw new IllegalStateException("Identity fixture unavailable; see " + identityLog);
            Thread.sleep(200);
        }
        var ds = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        try (var connection = ds.getConnection();
                var statement = connection.prepareStatement(
                        "INSERT INTO administrators(id,username,display_name,password_hash,enabled) VALUES (?,?,?,?,true)")) {
            statement.setObject(1, UUID.randomUUID());
            statement.setString(2, USER);
            statement.setString(3, "Backoffice User");
            statement.setString(
                    4,
                    PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(PASSWORD));
            statement.executeUpdate();
            statement.setObject(1, UUID.randomUUID());
            statement.setString(2, USER_B);
            statement.setString(3, "Backoffice User B");
            statement.setString(
                    4,
                    PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(PASSWORD_B));
            statement.executeUpdate();
        }
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        UUID administrator = jdbc.queryForObject("SELECT id FROM administrators WHERE username = ?", UUID.class, USER);
        UUID administratorB =
                jdbc.queryForObject("SELECT id FROM administrators WHERE username = ?", UUID.class, USER_B);
        UUID role = jdbc.queryForObject("SELECT id FROM roles WHERE code = 'SUPER_ADMIN'", UUID.class);
        UUID permission = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO permissions(id,code,audience) VALUES (?, 'bff-test:read', 'ecommerce-api')", permission);
        UUID shopReadPermission =
                jdbc.queryForObject("SELECT id FROM permissions WHERE code = 'shop:read'", UUID.class);
        UUID shopWritePermission =
                jdbc.queryForObject("SELECT id FROM permissions WHERE code = 'shop:write'", UUID.class);
        jdbc.update("INSERT INTO administrator_roles(administrator_id,role_id) VALUES (?,?)", administrator, role);
        jdbc.update("INSERT INTO administrator_roles(administrator_id,role_id) VALUES (?,?)", administratorB, role);
        jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES (?,?)", role, permission);
        jdbc.update(
                "INSERT INTO role_permissions(role_id,permission_id) VALUES (?,?),(?,?)",
                role,
                shopReadPermission,
                role,
                shopWritePermission);
        new JdbcRegisteredClientRepository(new org.springframework.jdbc.core.JdbcTemplate(ds))
                .save(RegisteredClient.withId(UUID.randomUUID().toString())
                        .clientId("backoffice-bff")
                        .clientSecret(PasswordEncoderFactories.createDelegatingPasswordEncoder()
                                .encode(SECRET))
                        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                        .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                        .redirectUri("http://localhost:3000/login/oauth2/code/identity")
                        .postLogoutRedirectUri("http://localhost:3000/bff/logout/callback")
                        .scope("openid")
                        .scope("profile")
                        .scope("ecommerce.api")
                        .scope("identity.admin")
                        .scope("media.api")
                        .clientSettings(ClientSettings.builder()
                                .requireProofKey(true)
                                .requireAuthorizationConsent(false)
                                .build())
                        .tokenSettings(TokenSettings.builder()
                                .accessTokenTimeToLive(Duration.ofMinutes(5))
                                .refreshTokenTimeToLive(Duration.ofHours(8))
                                .reuseRefreshTokens(false)
                                .build())
                        .build());
        downstream = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        var decoder = NimbusJwtDecoder.withJwkSetUri(issuer + "/oauth2/jwks").build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                jwt -> jwt.getAudience().contains("ecommerce-api")
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
        downstream.createContext("/api/probe", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            received.set(headers);
            int status;
            try {
                var jwt = decoder.decode(headers.get("Authorization").substring(7));
                String query = exchange.getRequestURI().getQuery();
                if ("delegation-unauthenticated".equals(query)) {
                    status = 401;
                } else if ("delegation-forbidden".equals(query)) {
                    status = 403;
                } else {
                    String required = query == null ? "bff-test:read" : "bff-test:write";
                    status = jwt.getClaimAsStringList("permissions").contains(required) ? 200 : 403;
                }
            } catch (Exception error) {
                status = 401;
            }
            String responseBody = switch (status) {
                case 200 -> "{\"ok\":true}";
                case 401 ->
                    "{\"type\":\"urn:ecommerce:problem:unauthenticated\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Authentication is required.\",\"code\":\"UNAUTHENTICATED\"}";
                default ->
                    "{\"type\":\"urn:ecommerce:problem:forbidden\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"The operation is not permitted.\",\"code\":\"FORBIDDEN\"}";
            };
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .add("Content-Type", status == 200 ? "application/json" : "application/problem+json");
            if (status == 401) exchange.getResponseHeaders().add("WWW-Authenticate", "Bearer");
            if (status == 403) {
                exchange.getResponseHeaders().add("WWW-Authenticate", "Bearer error=\"insufficient_scope\"");
            }
            exchange.getResponseHeaders().add("Set-Cookie", "downstream=must-not-relay");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        downstream.createContext("/api/shops", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            received.set(headers);
            receivedPath.set(exchange.getRequestURI().toString());
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status;
            if (exchange.getRequestURI().getPath().endsWith("/media/upload-intents")
                    && exchange.getRequestMethod().equals("POST")) {
                status = 201;
            } else if (exchange.getRequestURI().getPath().contains("/media/")
                    || exchange.getRequestURI().getPath().endsWith("/media")) {
                status = 404;
            } else
                try {
                    var jwt = decoder.decode(headers.get("Authorization").substring(7));
                    String permissionCode = exchange.getRequestMethod().equals("GET") ? "shop:read" : "shop:write";
                    status = jwt.getClaimAsStringList("permissions").contains(permissionCode) ? 200 : 403;
                } catch (Exception error) {
                    status = 401;
                }
            String body = status == 201
                    ? "{\"accepted\":true}"
                    : status == 200
                            ? exchange.getRequestMethod().equals("GET")
                                    ? "{\"content\":[],\"totalElements\":0,\"totalPages\":0,\"number\":0,\"size\":20}"
                                    : "{\"id\":\"22222222-2222-4222-8222-222222222222\",\"name\":\"Owner Shop\",\"slug\":\"owner-shop\",\"version\":2}"
                            : "{\"type\":\"urn:ecommerce:problem:forbidden\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"Denied\",\"code\":\"FORBIDDEN\"}";
            byte[] response = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .add(
                            "Content-Type",
                            status == 200 || status == 201 ? "application/json" : "application/problem+json");
            exchange.getResponseHeaders().add("Set-Cookie", "shop-downstream=must-not-relay");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        var mediaDecoder =
                NimbusJwtDecoder.withJwkSetUri(issuer + "/oauth2/jwks").build();
        mediaDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                jwt -> jwt.getAudience().contains("media-api")
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
        downstream.createContext("/api/admin/media", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            received.set(headers);
            receivedPath.set(exchange.getRequestURI().getPath());
            int status;
            String response;
            try {
                var jwt = mediaDecoder.decode(headers.get("Authorization").substring(7));
                String mediaPermission = switch (exchange.getRequestMethod()) {
                    case "GET" -> "media:read";
                    case "DELETE" -> "media:delete";
                    default -> "media:upload";
                };
                status = jwt.getClaimAsStringList("permissions").contains(mediaPermission)
                        ? exchange.getRequestMethod().equals("GET") ? 200 : 201
                        : 403;
                response = status == 200 || status == 201
                        ? "{\"accepted\":true}"
                        : "{\"type\":\"urn:ecommerce:problem:forbidden\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"Denied\",\"code\":\"FORBIDDEN\"}";
            } catch (Exception error) {
                status = 401;
                response =
                        "{\"type\":\"urn:ecommerce:problem:unauthorized\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Denied\",\"code\":\"UNAUTHENTICATED\"}";
            }
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .add(
                            "Content-Type",
                            status == 200 || status == 201 ? "application/json" : "application/problem+json");
            exchange.getResponseHeaders().add("Set-Cookie", "media-downstream=must-not-relay");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        downstream.createContext("/api/admin/variant-options", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            received.set(headers);
            receivedPath.set(exchange.getRequestURI().toString());
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status;
            String response;
            try {
                var jwt = decoder.decode(headers.get("Authorization").substring(7));
                String requiredPermission =
                        exchange.getRequestMethod().equals("GET") ? "variant-option:read" : "variant-option:write";
                status = jwt.getClaimAsStringList("permissions").contains(requiredPermission)
                        ? (exchange.getRequestMethod().equals("GET") ? 200 : 201)
                        : 403;
                response = status == 200 || status == 201
                        ? "{\"accepted\":true}"
                        : "{\"type\":\"urn:ecommerce:problem:forbidden\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"Denied\",\"code\":\"FORBIDDEN\"}";
            } catch (Exception error) {
                status = 401;
                response =
                        "{\"type\":\"urn:ecommerce:problem:unauthorized\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Denied\",\"code\":\"UNAUTHENTICATED\"}";
            }
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .add("Content-Type", status < 400 ? "application/json" : "application/problem+json");
            exchange.getResponseHeaders().add("Cache-Control", "no-store");
            exchange.getResponseHeaders().add("Set-Cookie", "variant-option=must-not-relay");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        var identityDecoder =
                NimbusJwtDecoder.withJwkSetUri(issuer + "/oauth2/jwks").build();
        identityDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                jwt -> jwt.getAudience().contains("identity-api")
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
        downstream.createContext("/api/admin/administrators", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            received.set(headers);
            receivedPath.set(exchange.getRequestURI().toString());
            int status;
            try {
                var jwt = identityDecoder.decode(headers.get("Authorization").substring(7));
                status = jwt.getClaimAsStringList("permissions").contains("administrator:read") ? 200 : 403;
            } catch (Exception error) {
                status = 401;
            }
            byte[] body = (status == 200
                            ? "{\"items\":[{\"id\":\"11111111-1111-4111-8111-111111111111\",\"username\":\"shop-owner\",\"displayName\":\"Shop Owner\",\"enabled\":true,\"roleCodes\":[]}],\"page\":0,\"size\":20,\"total\":1}"
                            : "{\"type\":\"urn:ecommerce:problem:forbidden\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"Denied\",\"code\":\"FORBIDDEN\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .add("Content-Type", status == 200 ? "application/json" : "application/problem+json");
            exchange.getResponseHeaders().add("Set-Cookie", "identity-downstream=must-not-relay");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        downstream.createContext("/api/admin/administrators/", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            received.set(headers);
            receivedPath.set(exchange.getRequestURI().toString());
            String id = exchange.getRequestURI()
                    .getPath()
                    .substring(exchange.getRequestURI().getPath().lastIndexOf('/') + 1);
            byte[] body = ("{\"id\":\"" + id
                            + "\",\"username\":\"shop-owner\",\"displayName\":\"Shop Owner\",\"enabled\":true,\"roleCodes\":[\"SHOP_OWNER\"]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.getResponseHeaders().add("Set-Cookie", "identity-downstream=must-not-relay");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        downstream.start();
        settings = new String[] {
            "--server.port=" + bffPort,
            "--logging.level.org.springframework=INFO",
            "--debug=false",
            "--spring.main.web-application-type=reactive",
            "--spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "--spring.data.redis.host=" + REDIS.getHost(),
            "--spring.data.redis.port=" + REDIS.getMappedPort(6379),
            "--spring.data.redis.password=",
            "--spring.security.oauth2.client.provider.identity.issuer-uri=" + issuer,
            "--spring.security.oauth2.client.registration.identity.client-secret=" + SECRET,
            "--spring.security.oauth2.client.registration.identity.redirect-uri=http://localhost:3000/login/oauth2/code/identity",
            "--spring.security.oauth2.client.registration.identity.scope=openid,profile,ecommerce.api,identity.admin,media.api",
            "--bff.public-origin=http://localhost:3000",
            "--bff.secure-cookie=false",
            "--bff.ecommerce-uri=http://localhost:" + downstream.getAddress().getPort(),
            "--bff.media-uri=http://localhost:" + downstream.getAddress().getPort(),
            "--bff.identity-uri=http://localhost:" + downstream.getAddress().getPort()
        };
        restart();
        cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        browser = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    static void restart() {
        if (bff != null) bff.close();
        bff = new SpringApplicationBuilder(BackofficeBffApplication.class, TimeFixture.class).run(settings);
    }

    static org.springframework.security.oauth2.client.OAuth2AuthorizedClient storedAuthorizedClient(
            org.springframework.session.Session session) {
        for (String attributeName : session.getAttributeNames()) {
            Object attribute = session.getAttribute(attributeName);
            if (attribute instanceof Map<?, ?> values) {
                for (Object value : values.values()) {
                    if (value instanceof org.springframework.security.oauth2.client.OAuth2AuthorizedClient client)
                        return client;
                }
            }
        }
        throw new AssertionError("Authorized client was not persisted in the WebSession.");
    }

    @AfterAll
    static void stop() throws Exception {
        if (bff != null) bff.close();
        if (downstream != null) downstream.stop(0);
        REDIS.stop();
        if (identity != null) {
            identity.destroy();
            if (!identity.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) identity.destroyForcibly();
        }
        if (keys != null) Files.deleteIfExists(keys);
    }

    @Test
    void anonymousLogoutReturnsToThePublicUnconfirmedRecoveryPage() throws Exception {
        cookies.getCookieStore().removeAll();
        HttpClient anonymousBrowser = HttpClient.newHttpClient();
        var csrf = anonymousBrowser.send(
                HttpRequest.newBuilder(URI.create(base + "/bff/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(csrf.statusCode()).isEqualTo(200);
        String csrfToken = field(csrf.body(), "token");
        String sessionCookie = cookiePair(csrf);

        var logout = anonymousBrowser.send(
                HttpRequest.newBuilder(URI.create(base + "/bff/logout"))
                        .header("Cookie", sessionCookie)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString("_csrf=" + encode(csrfToken)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(logout.statusCode()).isEqualTo(302);
        assertThat(logout.headers().firstValue("Location")).contains("http://localhost:3000/login?logout=unconfirmed");
        assertThat(logout.headers().firstValue("Cache-Control")).contains("no-store");
        var session = anonymousBrowser.send(
                HttpRequest.newBuilder(URI.create(base + "/bff/session"))
                        .header("Cookie", sessionCookie)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(session.statusCode()).isEqualTo(401);
    }

    @Test
    void staleMultiTabSessionCanUseFreshCsrfAndReachTheUnconfirmedRecoveryPage() throws Exception {
        cookies.getCookieStore().removeAll();
        login("/");
        String staleCookie = "BACKOFFICE_SESSION="
                + cookies.getCookieStore().getCookies().stream()
                        .filter(cookie -> cookie.getName().equals("BACKOFFICE_SESSION"))
                        .findFirst()
                        .orElseThrow()
                        .getValue();
        String csrfToken = field(get("/bff/csrf").body(), "token");
        assertThat(postForm("/bff/logout", "_csrf=" + encode(csrfToken)).statusCode())
                .isEqualTo(303);

        HttpClient staleTab = HttpClient.newHttpClient();
        var refreshedCsrf = staleTab.send(
                HttpRequest.newBuilder(URI.create(base + "/bff/csrf"))
                        .header("Cookie", staleCookie)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(refreshedCsrf.statusCode()).isEqualTo(200);
        String freshCookie = cookiePair(refreshedCsrf);
        assertThat(freshCookie).isNotEqualTo(staleCookie);

        var recovery = staleTab.send(
                HttpRequest.newBuilder(URI.create(base + "/bff/logout"))
                        .header("Cookie", freshCookie)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "_csrf=" + encode(field(refreshedCsrf.body(), "token"))))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(recovery.statusCode()).isEqualTo(302);
        assertThat(recovery.headers().firstValue("Location"))
                .contains("http://localhost:3000/login?logout=unconfirmed");
    }

    @Test
    void realLoginRedisRestartRelayLogoutAndExpiry() throws Exception {
        cookies.getCookieStore().removeAll();
        assertThat(get("/bff/session").statusCode()).isEqualTo(401);
        assertThat(post("/bff/logout", null).statusCode()).isEqualTo(403);
        login("/a/..//evil.example");
        assertThat(bff.getBeansOfType(org.springframework.session.data.redis.ReactiveRedisSessionRepository.class))
                .hasSize(1);
        var session = get("/bff/session");
        assertThat(session.statusCode()).isEqualTo(200);
        assertThat(session.body()).contains("subject").doesNotContain("access_token", "refresh_token", SECRET);
        assertThat(session.body()).contains("\"username\":\"bff.test\"");
        assertThat(session.body()).contains("\"displayName\":\"Backoffice User\"");
        assertThat(session.headers().firstValue("Cache-Control")).contains("no-store");
        String sessionId = cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals("BACKOFFICE_SESSION"))
                .findFirst()
                .orElseThrow()
                .getValue();
        var relay = browser.send(
                HttpRequest.newBuilder(URI.create(base + "/api/ecommerce/probe"))
                        .header("Authorization", "Bearer forged")
                        .header("X-User-Id", "forged")
                        .header("X-Actor-Id", "forged")
                        .header("X-Forwarded-User", "forged")
                        .header("X-CSRF-TOKEN", "must-not-relay")
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(relay.statusCode()).isEqualTo(200);
        assertThat(received.get().get("Authorization")).startsWith("Bearer ").doesNotContain("forged");
        assertThat(received.get())
                .doesNotContainKeys("Cookie", "X-CSRF-TOKEN", "X-User-Id", "X-Actor-Id", "X-Forwarded-User");
        assertThat(relay.headers().allValues("Set-Cookie")).noneMatch(value -> value.contains("downstream="));
        var ownedShops = get("/api/ecommerce/shops?page=0&size=20");
        assertThat(ownedShops.statusCode()).isEqualTo(200);
        assertThat(receivedPath.get()).isEqualTo("/api/shops?page=0&size=20");
        assertThat(received.get().get("Authorization")).startsWith("Bearer ");
        assertThat(received.get()).doesNotContainKeys("Cookie", "X-CSRF-TOKEN", "X-User-Id");
        assertThat(ownedShops.headers().allValues("Set-Cookie")).noneMatch(value -> value.contains("shop-downstream="));
        String shopCsrf = field(get("/bff/csrf").body(), "token");
        String profileBody =
                "{\"name\":\"Owner Shop\",\"slug\":\"owner-shop\",\"description\":null,\"visibility\":\"PRIVATE\",\"expectedVersion\":1}";
        var profileUpdate = send(
                HttpRequest.newBuilder(URI.create(base + "/api/ecommerce/shops/22222222-2222-4222-8222-222222222222"))
                        .header("Content-Type", "application/json")
                        .header("X-CSRF-TOKEN", shopCsrf)
                        .PUT(HttpRequest.BodyPublishers.ofString(profileBody))
                        .build());
        assertThat(profileUpdate.statusCode()).isEqualTo(200);
        assertThat(receivedPath.get()).isEqualTo("/api/shops/22222222-2222-4222-8222-222222222222");
        assertThat(receivedBody.get()).isEqualTo(profileBody);
        assertThat(received.get().get("Authorization")).startsWith("Bearer ");
        assertThat(received.get()).doesNotContainKeys("Cookie", "X-CSRF-TOKEN", "X-User-Id");
        assertThat(profileUpdate.headers().allValues("Set-Cookie"))
                .noneMatch(value -> value.contains("shop-downstream="));
        var profileUpdateWithoutCsrf = send(
                HttpRequest.newBuilder(URI.create(base + "/api/ecommerce/shops/22222222-2222-4222-8222-222222222222"))
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString(profileBody))
                        .build());
        assertThat(profileUpdateWithoutCsrf.statusCode()).isEqualTo(403);
        assertThat(get("/api/ecommerce/probe?forbidden").statusCode()).isEqualTo(403);
        var delegationUnauthorized = get("/api/ecommerce/probe?delegation-unauthenticated");
        assertThat(delegationUnauthorized.statusCode()).isEqualTo(401);
        assertThat(delegationUnauthorized.headers().firstValue("WWW-Authenticate"))
                .contains("Bearer");
        assertThat(delegationUnauthorized.body()).contains("UNAUTHENTICATED");
        var delegationForbidden = get("/api/ecommerce/probe?delegation-forbidden");
        assertThat(delegationForbidden.statusCode()).isEqualTo(403);
        assertThat(delegationForbidden.headers().firstValue("WWW-Authenticate"))
                .contains("Bearer error=\"insufficient_scope\"");
        assertThat(delegationForbidden.body()).contains("FORBIDDEN");
        assertThat(get("/bff/session").statusCode()).isEqualTo(200);
        var variantList = get("/api/ecommerce/admin/variant-options?q=color&sortBy=code");
        assertThat(variantList.statusCode()).isEqualTo(200);
        assertThat(receivedPath.get()).isEqualTo("/api/admin/variant-options?q=color&sortBy=code");
        assertThat(received.get().get("Authorization")).startsWith("Bearer ");
        assertThat(variantList.headers().allValues("Set-Cookie")).noneMatch(value -> value.contains("variant-option="));
        String csrfForOption = field(get("/bff/csrf").body(), "token");
        var createOption = send(HttpRequest.newBuilder(URI.create(base + "/api/ecommerce/admin/variant-options"))
                .header("Content-Type", "application/json")
                .header("X-CSRF-TOKEN", csrfForOption)
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"Color\"}"))
                .build());
        assertThat(createOption.statusCode()).isEqualTo(201);
        assertThat(receivedBody.get()).isEqualTo("{\"name\":\"Color\"}");
        assertThat(received.get()).doesNotContainKeys("Cookie", "X-CSRF-TOKEN");
        var missingCsrf = send(HttpRequest.newBuilder(URI.create(base + "/api/ecommerce/admin/variant-options"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"Color\"}"))
                .build());
        assertThat(missingCsrf.statusCode()).isEqualTo(403);
        assertThat(get("/bff/session").statusCode()).isEqualTo(200);
        restart();
        assertThat(get("/bff/session").statusCode()).isEqualTo(200);
        assertThat(get("/api/ecommerce/probe").statusCode()).isEqualTo(200);
        String csrf = field(get("/bff/csrf").body(), "token");
        assertThat(postForm("/bff/logout", "_csrf=invalid").statusCode()).isEqualTo(403);
        var logout = postForm("/bff/logout", "_csrf=" + encode(csrf));
        assertThat(logout.statusCode()).isEqualTo(303);
        URI endSession = URI.create(logout.headers().firstValue("Location").orElseThrow());
        Map<String, String> endSessionParameters = query(endSession.getRawQuery());
        assertThat(endSessionParameters).containsKeys("id_token_hint", "post_logout_redirect_uri", "state");
        String idTokenSessionId = com.nimbusds.jwt.SignedJWT.parse(endSessionParameters.get("id_token_hint"))
                .getJWTClaimsSet()
                .getStringClaim("sid");
        assertThat(idTokenSessionId).isNotBlank();
        var identityLogout = send(HttpRequest.newBuilder(endSession).GET().build());
        assertThat(identityLogout.statusCode())
                .withFailMessage(
                        "Identity logout response was %s: %s", identityLogout.statusCode(), identityLogout.body())
                .isIn(302, 303);
        URI callback =
                URI.create(identityLogout.headers().firstValue("Location").orElseThrow());
        assertThat(callback.getRawPath()).isEqualTo("/bff/logout/callback");
        assertThat(query(callback.getRawQuery()).get("state"))
                .isEqualTo(query(endSession.getRawQuery()).get("state"));
        var completed =
                send(HttpRequest.newBuilder(URI.create(callback.toString().replace("http://localhost:3000", base)))
                        .GET()
                        .build());
        assertThat(completed.statusCode()).isEqualTo(303);
        assertThat(completed.headers().firstValue("Location")).contains("http://localhost:3000/login?logout=complete");
        assertThat(get("/bff/session").statusCode()).isEqualTo(401);
        // Replay the actual pre-logout cookie independently of the browser's cookie deletion.
        var replay = HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create(base + "/bff/session"))
                                .header("Cookie", "BACKOFFICE_SESSION=" + sessionId)
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(replay.statusCode()).isEqualTo(401);
        URI freshAuthorization = authorizationLocation("/", null);
        var freshChallenge =
                send(HttpRequest.newBuilder(freshAuthorization).GET().build());
        assertThat(freshChallenge.headers().firstValue("Location").orElseThrow())
                .contains("/login");
        login("/");
        login("/orders?state=pending%20review#section%201", "/orders?state=pending%20review#section%201");
        assertThat(get("/api/ecommerce/probe").statusCode()).isEqualTo(200);
        Instant expires = com.nimbusds.jwt.JWTParser.parse(
                        received.get().get("Authorization").substring(7))
                .getJWTClaimsSet()
                .getExpirationTime()
                .toInstant();
        String currentSessionId = cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("BACKOFFICE_SESSION"))
                .findFirst()
                .orElseThrow()
                .getValue();
        var stored = (org.springframework.session.Session)
                bff.getBean(org.springframework.session.ReactiveSessionRepository.class)
                        .findById(currentSessionId)
                        .block();
        assertThat(stored).isNotNull();
        org.springframework.security.oauth2.client.OAuth2AuthorizedClient storedClient = null;
        for (String attributeName : stored.getAttributeNames()) {
            Object attribute = stored.getAttribute(attributeName);
            if (attribute instanceof Map<?, ?> values) {
                for (Object value : values.values()) {
                    if (value instanceof org.springframework.security.oauth2.client.OAuth2AuthorizedClient client)
                        storedClient = client;
                }
            }
        }
        assertThat(storedClient).isNotNull();
        assertThat(storedClient.getRefreshToken()).isNotNull();
        String previousAccessToken = storedClient.getAccessToken().getTokenValue();
        // Both response metadata and JWT exp constrain usability. Derive the
        // actual persisted bound rather than assuming their rounding is equal.
        if (storedClient.getAccessToken().getExpiresAt().isBefore(expires))
            expires = storedClient.getAccessToken().getExpiresAt();
        testNow.set(expires.minusSeconds(20));
        assertThat(get("/bff/session").statusCode()).isEqualTo(200);
        assertThat(get("/api/ecommerce/probe").statusCode()).isEqualTo(200);
        String refreshedAccessToken = received.get().get("Authorization").substring("Bearer ".length());
        assertThat(refreshedAccessToken).isNotEqualTo(previousAccessToken);
        Instant refreshedExpiry = com.nimbusds.jwt.JWTParser.parse(refreshedAccessToken)
                .getJWTClaimsSet()
                .getExpirationTime()
                .toInstant();
        int refreshHistoryBefore = refreshHistoryCount();
        testNow.set(refreshedExpiry.minusSeconds(20));
        int secondPort = port();
        ConfigurableApplicationContext secondBff = new SpringApplicationBuilder(
                        BackofficeBffApplication.class, TimeFixture.class)
                .run(withSetting(settings, "--server.port=", String.valueOf(secondPort)));
        try {
            HttpClient concurrentBrowser = HttpClient.newHttpClient();
            String sessionCookie = "BACKOFFICE_SESSION=" + currentSessionId;
            var firstRefresh = concurrentBrowser.sendAsync(
                    HttpRequest.newBuilder(URI.create(base + "/bff/session"))
                            .header("Cookie", sessionCookie)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            var secondRefresh = concurrentBrowser.sendAsync(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + secondPort + "/bff/session"))
                            .header("Cookie", sessionCookie)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            // The test clock is moved forward to make the old token refreshable,
            // while Identity issues the replacement against wall-clock time.
            // Move BFF time back as soon as the first exchange consumes its
            // refresh token so a waiter evaluates the replacement as fresh.
            long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (refreshHistoryCount() == refreshHistoryBefore && System.nanoTime() < deadline) Thread.sleep(10);
            assertThat(refreshHistoryCount()).isEqualTo(refreshHistoryBefore + 1);
            testNow.set(Instant.now());
            assertThat(firstRefresh.get().statusCode()).isEqualTo(200);
            assertThat(secondRefresh.get().statusCode()).isEqualTo(200);
        } finally {
            secondBff.close();
        }
        int refreshHistoryAfter = refreshHistoryCount();
        assertThat(refreshHistoryAfter).isEqualTo(refreshHistoryBefore + 1);
        testNow.set(null);
        restart();
        assertThat(get("/bff/session").statusCode()).isEqualTo(200);
        assertThat(get("/api/ecommerce/probe").statusCode()).isEqualTo(200);
        testNow.set(null);
        login("/");
        String[] healthySettings = settings;
        try {
            settings = withSetting(settings, "--bff.ecommerce-uri=", "http://localhost:" + port());
            restart();
            var unavailableBackend = get("/api/ecommerce/probe");
            assertThat(unavailableBackend.statusCode()).isEqualTo(502);
            assertThat(unavailableBackend.body()).contains("BAD_GATEWAY").doesNotContain("Exception", "localhost");
            assertThat(get("/bff/session").statusCode()).isEqualTo(200);

            settings = withSetting(settings, "--spring.data.redis.port=", String.valueOf(port()));
            restart();
            var unavailable = HttpClient.newHttpClient()
                    .send(
                            HttpRequest.newBuilder(URI.create(base + "/bff/session"))
                                    .header("Cookie", "BACKOFFICE_SESSION=" + sessionId)
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertThat(unavailable.statusCode()).isEqualTo(503);
        } finally {
            settings = healthySettings;
            restart();
        }
        URI localeAfterOutage = authorizationLocation("/", "vi");
        assertThat(query(localeAfterOutage.getRawQuery()).get("ui_locales")).isEqualTo("vi");
    }

    private static int refreshHistoryCount() {
        return new org.springframework.jdbc.core.JdbcTemplate(new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()))
                .queryForObject("SELECT COUNT(*) FROM refresh_token_history", Integer.class);
    }

    @Test
    void returnPathsCannotEscapeOrLoop() {
        assertThat(BrowserBoundaryFilter.safeReturn("/a/..//evil.example")).isEqualTo("/");
        assertThat(BrowserBoundaryFilter.safeReturn("//evil.example")).isEqualTo("/");
        assertThat(BrowserBoundaryFilter.safeReturn("/oauth2/authorization/identity"))
                .isEqualTo("/");
        assertThat(BrowserBoundaryFilter.safeReturn("/orders?state=pending")).isEqualTo("/orders?state=pending");
        assertThat(BrowserBoundaryFilter.safeReturn("/orders?state=pending%20review#section%201"))
                .isEqualTo("/orders?state=pending%20review#section%201");
    }

    @Test
    void identityAdministratorRoutesRelayOnlyReadScopedTokensAndSanitizeHeaders() throws Exception {
        cookies.getCookieStore().removeAll();
        login("/");
        String csrf = field(get("/bff/csrf").body(), "token");
        var list = browser.send(
                HttpRequest.newBuilder(URI.create(base + "/api/identity/admin/administrators?page=0&size=20"))
                        .header("Authorization", "Bearer forged")
                        .header("X-User", "forged")
                        .header("X-User-Id", "forged")
                        .header("X-CSRF-TOKEN", csrf)
                        .header("Forwarded", "for=attacker;host=evil.example")
                        .header("X-Forwarded-For", "203.0.113.10")
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.body()).contains("Shop Owner");
        assertThat(receivedPath.get()).isEqualTo("/api/admin/administrators?page=0&size=20");
        assertThat(received.get().get("Authorization")).startsWith("Bearer ").doesNotContain("forged");
        assertThat(received.get())
                .doesNotContainKeys("Cookie", "X-CSRF-TOKEN", "X-User", "X-User-Id", "Forwarded", "X-Forwarded-For");
        assertThat(list.headers().allValues("Set-Cookie")).noneMatch(value -> value.contains("identity-downstream="));

        String id = "11111111-1111-4111-8111-111111111111";
        var detail = get("/api/identity/admin/administrators/" + id);
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(detail.body()).contains("SHOP_OWNER");
        assertThat(receivedPath.get()).isEqualTo("/api/admin/administrators/" + id);

        var forwardedPath = receivedPath.get();
        var write = post("/api/identity/admin/administrators", csrf);
        assertThat(write.statusCode()).isEqualTo(404);
        assertThat(receivedPath.get()).isEqualTo(forwardedPath);
    }

    @Test
    void mediaRoutesRequireSessionAndCsrfAndAllowOnlyTheApprovedRelayedEndpoints() throws Exception {
        cookies.getCookieStore().removeAll();
        login("/");
        assertThat(post("/api/media/admin/media/upload-intents", null).statusCode())
                .isEqualTo(403);

        String csrf = field(get("/bff/csrf").body(), "token");
        var upload = browser.send(
                HttpRequest.newBuilder(URI.create(base + "/api/media/admin/media/upload-intents"))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer forged")
                        .header("X-User-Id", "forged")
                        .header("X-CSRF-TOKEN", csrf)
                        .POST(HttpRequest.BodyPublishers.ofString("{\"items\":[]}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(upload.statusCode()).isEqualTo(201);
        assertThat(receivedPath.get()).isEqualTo("/api/admin/media/upload-intents");
        assertThat(received.get().get("Authorization")).startsWith("Bearer ").doesNotContain("forged");
        assertThat(received.get()).doesNotContainKeys("Cookie", "X-CSRF-TOKEN", "X-User-Id");
        assertThat(upload.headers().allValues("Set-Cookie")).noneMatch(value -> value.contains("media-downstream="));

        assertThat(post("/api/media/admin/media/upload-intents/complete", csrf).statusCode())
                .isEqualTo(201);
        assertThat(receivedPath.get()).isEqualTo("/api/admin/media/upload-intents/complete");
        assertThat(post("/api/media/admin/media/upload-intents/status", csrf).statusCode())
                .isEqualTo(201);
        assertThat(receivedPath.get()).isEqualTo("/api/admin/media/upload-intents/status");
        assertThat(get("/api/media/admin/media/00000000-0000-0000-0000-000000000001")
                        .statusCode())
                .isEqualTo(200);
        assertThat(receivedPath.get()).isEqualTo("/api/admin/media/00000000-0000-0000-0000-000000000001");

        assertThat(post("/api/media/shops/00000000-0000-0000-0000-000000000001/media/upload-intents", csrf)
                        .statusCode())
                .isEqualTo(201);
        assertThat(receivedPath.get())
                .isEqualTo("/api/shops/00000000-0000-0000-0000-000000000001/media/upload-intents");
        assertThat(post("/api/media/shops/00000000-0000-0000-0000-000000000001/media", csrf)
                        .statusCode())
                .isEqualTo(404);

        assertThat(get("/api/media/admin/media/00000000-0000-0000-0000-000000000001")
                        .statusCode())
                .isEqualTo(200);
        assertThat(get("/api/media/admin/media/upload-intents").statusCode()).isEqualTo(404);
        assertThat(post("/api/media/admin/media", csrf).statusCode()).isEqualTo(201);
        assertThat(receivedPath.get()).isEqualTo("/api/admin/media");
        assertThat(get("/api/media/cloudinary/notifications").statusCode()).isEqualTo(404);
    }

    @Test
    void mediaDownstreamRejectsTokenWhenBffDoesNotRequestMediaScope() throws Exception {
        String[] healthySettings = settings;
        try {
            cookies.getCookieStore().removeAll();
            settings = withSetting(
                    settings,
                    "--spring.security.oauth2.client.registration.identity.scope=",
                    "openid,profile,ecommerce.api");
            restart();
            login("/");
            String csrf = field(get("/bff/csrf").body(), "token");
            var denied = browser.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/media/admin/media/upload-intents"))
                            .header("Content-Type", "application/json")
                            .header("X-CSRF-TOKEN", csrf)
                            .POST(HttpRequest.BodyPublishers.ofString("{\"items\":[]}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(denied.statusCode()).isEqualTo(401);
        } finally {
            settings = healthySettings;
            cookies.getCookieStore().removeAll();
            restart();
        }
    }

    @Test
    void forwardsOnlyTheFirstSupportedLocaleWithoutLosingPkceParameters() throws Exception {
        URI vietnamese = authorizationLocation("/orders", "fr-FR vi-VN en-US");
        Map<String, String> parameters = query(vietnamese.getRawQuery());

        assertThat(parameters.get("ui_locales")).isEqualTo("vi");
        assertThat(parameters).containsKeys("state", "nonce", "code_challenge");
        assertThat(parameters.get("code_challenge_method")).isEqualTo("S256");
        assertThat(java.net.URLDecoder.decode(vietnamese.toString(), StandardCharsets.UTF_8))
                .contains("http://localhost:3000/login/oauth2/code/identity");

        URI unsupported = authorizationLocation("/", "fr-FR xx-ZZ");
        assertThat(query(unsupported.getRawQuery())).doesNotContainKey("ui_locales");
    }

    @Test
    void forwardsOnlySupportedThemeHintsWithoutChangingOidcSecurityParameters() throws Exception {
        URI dark = authorizationLocation("/orders?state=pending#section", "unsupported", "dark");
        Map<String, String> parameters = query(dark.getRawQuery());

        assertThat(parameters.get("ui_theme")).isEqualTo("dark");
        assertThat(parameters).doesNotContainKey("ui_locales");
        assertThat(parameters).containsKeys("state", "nonce", "code_challenge");
        assertThat(parameters.get("code_challenge_method")).isEqualTo("S256");

        URI invalid = authorizationLocation("/", null, "dark;url(javascript:alert(1))");
        assertThat(query(invalid.getRawQuery())).doesNotContainKey("ui_theme");
    }

    @Test
    void keepsTheValidatedReturnPathWhenAuthorizationFails() throws Exception {
        cookies.getCookieStore().removeAll();
        String returnTo = "/brands?page=2#list";
        URI authorization = authorizationLocation(returnTo, "vi", "dark");
        String state = query(authorization.getRawQuery()).get("state");

        var failed = send(HttpRequest.newBuilder(
                        URI.create(base + "/login/oauth2/code/identity?error=access_denied&state=" + encode(state)))
                .GET()
                .build());

        assertThat(failed.statusCode()).isEqualTo(302);
        URI login = URI.create(failed.headers().firstValue("Location").orElseThrow());
        assertThat(login.getPath()).isEqualTo("/login");
        assertThat(query(login.getRawQuery()))
                .containsEntry("error", "authentication")
                .containsEntry("returnTo", returnTo);
    }

    static URI authorizationLocation(String target, String locales) throws Exception {
        return authorizationLocation(target, locales, null);
    }

    static URI authorizationLocation(String target, String locales, String theme) throws Exception {
        String url = base + "/oauth2/authorization/identity?returnTo=" + encode(target);
        if (locales != null) url += "&ui_locales=" + encode(locales);
        if (theme != null) url += "&ui_theme=" + encode(theme);
        var response = send(HttpRequest.newBuilder(URI.create(url)).GET().build());
        assertThat(response.statusCode()).isEqualTo(302);
        return URI.create(response.headers().firstValue("Location").orElseThrow());
    }

    static Map<String, String> query(String rawQuery) {
        var result = new LinkedHashMap<String, String>();
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            result.put(
                    java.net.URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    parts.length == 1 ? "" : java.net.URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return result;
    }

    static void login(String target) throws Exception {
        login(target, "/");
    }

    static void login(String target, String expectedReturnPath) throws Exception {
        var start = send(
                HttpRequest.newBuilder(URI.create(base + "/oauth2/authorization/identity?returnTo=" + encode(target)))
                        .header("X-Forwarded-Host", "evil.example")
                        .header("Forwarded", "host=evil.example;proto=https")
                        .GET()
                        .build());
        assertThat(start.statusCode()).isEqualTo(302);
        String authorize = start.headers().firstValue("Location").orElseThrow();
        assertThat(authorize).contains("code_challenge=", "code_challenge_method=S256");
        assertThat(java.net.URLDecoder.decode(authorize, StandardCharsets.UTF_8))
                .contains("http://localhost:3000/login/oauth2/code/identity");
        var auth = send(HttpRequest.newBuilder(URI.create(authorize)).GET().build());
        if (auth.headers().firstValue("Location").orElse("").contains("/login")) {
            var page = send(
                    HttpRequest.newBuilder(URI.create(issuer + "/login")).GET().build());
            var matcher =
                    Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(page.body());
            assertThat(matcher.find()).isTrue();
            send(HttpRequest.newBuilder(URI.create(issuer + "/login"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("username=" + encode(USER) + "&password="
                            + encode(PASSWORD) + "&_csrf=" + encode(matcher.group(1))))
                    .build());
            auth = send(HttpRequest.newBuilder(URI.create(authorize)).GET().build());
        }
        String callback = auth.headers().firstValue("Location").orElseThrow();
        assertThat(callback).contains("code=");
        var result = send(HttpRequest.newBuilder(URI.create(callback.replace("http://localhost:3000", base)))
                .GET()
                .build());
        assertThat(result.statusCode()).isEqualTo(302);
        assertThat(result.headers().firstValue("Location")).contains("http://localhost:3000" + expectedReturnPath);
    }

    static HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET().build());
    }

    static HttpResponse<String> post(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).POST(HttpRequest.BodyPublishers.noBody());
        if (token != null) request.header("X-CSRF-TOKEN", token);
        return send(request.build());
    }

    static HttpResponse<String> postForm(String path, String form) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build());
    }

    static HttpResponse<String> send(HttpRequest request) throws Exception {
        return browser.send(request, HttpResponse.BodyHandlers.ofString());
    }

    static String field(String json, String key) {
        var matcher = Pattern.compile("\"" + key + "\":\"([^\"]+)\"").matcher(json);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    static String cookiePair(HttpResponse<?> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(value -> value.startsWith("BACKOFFICE_SESSION="))
                .map(value -> value.substring(0, value.indexOf(';')))
                .findFirst()
                .orElseThrow();
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    static String[] withSetting(String[] current, String prefix, String value) {
        String[] updated = current.clone();
        for (int index = 0; index < updated.length; index++) {
            if (updated[index].startsWith(prefix)) {
                updated[index] = prefix + value;
                return updated;
            }
        }
        throw new IllegalArgumentException("Missing test setting: " + prefix);
    }

    static int port() throws Exception {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    // Optional local browser verification entry point. E2E scripts stay outside
    // tracked application sources; this reuses the disposable integration fixture.
    public static void main(String[] args) throws Exception {
        System.setProperty("bff.fixture.port", String.valueOf(port()));
        REDIS.start();
        POSTGRES.start();
        try {
            start();
            var process =
                    new ProcessBuilder("node", Path.of(args[0]).toAbsolutePath().toString());
            process.directory(Path.of("../../web/backoffice").toAbsolutePath().toFile());
            process.environment().put("BFF_UPSTREAM", base);
            process.environment().put("BROWSER_TEST_USER", USER);
            process.environment().put("BROWSER_TEST_PASSWORD", PASSWORD);
            process.environment().put("BROWSER_TEST_USER_B", USER_B);
            process.environment().put("BROWSER_TEST_PASSWORD_B", PASSWORD_B);
            process.inheritIO();
            if (process.start().waitFor() != 0) throw new IllegalStateException("Browser verification failed");
        } finally {
            stop();
            POSTGRES.stop();
        }
    }
}
