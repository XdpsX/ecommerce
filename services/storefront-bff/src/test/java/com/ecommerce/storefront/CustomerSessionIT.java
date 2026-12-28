package com.ecommerce.storefront;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "storefront.client-secret=fixture-secret",
            "storefront.public-origin=http://localhost:3100",
            "spring.data.redis.password="
        })
class CustomerSessionIT {
    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8.6.8").withExposedPorts(6379);

    static final String ORIGIN = "http://localhost:3100";
    static final String SESSION = "/api/storefront/session";
    static final String LOGIN = "/oauth2/authorization/storefront?returnTo=";
    static final String CALLBACK = "/login/oauth2/code/storefront?code=fixture&state=";
    static final String SUBJECT = UUID.randomUUID().toString();
    static final String SHOP = UUID.randomUUID().toString();
    static final String CART = "/api/storefront/customer/shops/" + SHOP + "/cart";
    static final JsonMapper JSON = new JsonMapper();
    static HttpServer upstream;
    static RSAKey key;
    static String issuer;
    static volatile String nonce;
    static volatile String account;
    static volatile boolean failRefresh;
    static volatile boolean drop;
    static final AtomicInteger refreshes = new AtomicInteger();
    static final AtomicInteger writes = new AtomicInteger();

    @LocalServerPort
    int port;

    final HttpClient browser =
            HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry properties) throws Exception {
        key = new RSAKeyGenerator(2048).keyID("fixture").generate();
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + upstream.getAddress().getPort();
        upstream.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String json = "{}";
                int status = 200;
                if (path.equals("/oauth2/jwks")) json = new JWKSet(key.toPublicJWK()).toString();
                else if (path.equals("/oauth2/token")) {
                    boolean refreshing = body.contains("grant_type=refresh_token");
                    if (refreshing) refreshes.incrementAndGet();
                    if (refreshing && failRefresh) status = 503;
                    else
                        try {
                            json = JSON.writeValueAsString(Map.of(
                                    "access_token",
                                    jwt("storefront-api", refreshing ? 300 : 25),
                                    "id_token",
                                    jwt("storefront-bff", 300),
                                    "token_type",
                                    "Bearer",
                                    "refresh_token",
                                    refreshing ? "next" : "original",
                                    "expires_in",
                                    300,
                                    "scope",
                                    "openid profile storefront.api"));
                        } catch (JOSEException error) {
                            throw new IOException(error);
                        }
                } else if (path.equals("/api/customer/shops/" + SHOP + "/orders")) {
                    writes.incrementAndGet();
                    if (drop) return;
                    status = 201;
                } else if (path.equals("/api/customer/shops/" + SHOP + "/cart")) {
                    writes.incrementAndGet();
                    var headers = exchange.getRequestHeaders();
                    if (!SUBJECT.equals(headers.getFirst("X-Storefront-Subject"))
                            || !headers.getFirst("Authorization").startsWith("Bearer ")
                            || headers.containsKey("Cookie")) status = 400;
                } else if (!path.equals("/api/public/shops/" + SHOP + "/cart/quote")
                        || exchange.getRequestHeaders().containsKey("Authorization")) status = 404;
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        upstream.start();
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", REDIS::getFirstMappedPort);
        properties.add("storefront.issuer", () -> issuer);
        properties.add("storefront.ecommerce-uri", () -> issuer);
    }

    @AfterAll
    static void stop() {
        if (upstream != null) upstream.stop(0);
    }

    @BeforeEach
    void reset() {
        account = SUBJECT;
        refreshes.set(0);
        writes.set(0);
        failRefresh = false;
        drop = false;
    }

    static String jwt(String audience, int lifetime) throws JOSEException {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(audience)
                .subject(account)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(lifetime)))
                .claim("scope", "openid profile storefront.api")
                .claim(
                        "permissions",
                        java.util.List.of("customer-order:create", "customer-order:read", "cart:read", "order:create"))
                .claim("rotation", refreshes.get())
                .claim("nonce", nonce)
                .claim("name", "Shopper")
                .build();
        var jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("fixture").build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
    }

    HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    String redirect(String path) throws Exception {
        var response = send(request(path));
        assertThat(response.statusCode()).isIn(302, 303);
        return response.headers().firstValue("Location").orElseThrow();
    }

    String parameter(String url, String name) {
        return UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(name);
    }

    void login() throws Exception {
        login("/en/shops/" + SHOP + "/cart");
    }

    void login(String target) throws Exception {
        String authorize = redirect(LOGIN + target);
        assertThat(authorize).contains("code_challenge_method=S256", "ui_locales=en");
        nonce = parameter(authorize, "nonce");
        assertThat(redirect(CALLBACK + parameter(authorize, "state"))).isEqualTo(ORIGIN + target);
    }

    HttpRequest.Builder write(String path, String method, String subject, String csrf) {
        return request(path)
                .header("Origin", ORIGIN)
                .header("Content-Type", "application/json")
                .header("X-Storefront-Subject", subject)
                .header("X-CSRF-TOKEN", csrf)
                .method(method, HttpRequest.BodyPublishers.ofString("{}"));
    }

    @Test
    void anonymousDiscoveryStateMismatchAndOrigin() throws Exception {
        var session = send(request(SESSION).header("Cookie", "BACKOFFICE_SESSION=other"));
        assertThat(session.headers().firstValue("Set-Cookie").orElseThrow())
                .contains("STOREFRONT_SESSION=", "SameSite=Lax")
                .containsIgnoringCase("HttpOnly")
                .doesNotContain("BACKOFFICE");
        assertThat(session.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
        assertThat(session.body()).contains("\"authenticated\":false");
        assertThat(send(request(CART)).statusCode()).isEqualTo(401);
        assertThat(send(write(CART, "PUT", SUBJECT, "expired")).statusCode()).isEqualTo(401);
        assertThat(send(request("/api/storefront/shops/" + SHOP + "/cart/quote")
                                .header("Origin", ORIGIN)
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString("x".repeat(32769))))
                        .statusCode())
                .isEqualTo(413);
        assertThat(send(request(SESSION).header("Origin", "https://other.invalid"))
                        .statusCode())
                .isEqualTo(403);
        assertThat(send(request("/api/storefront/shops/" + SHOP + "/cart/quote")
                                .header("Origin", ORIGIN)
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString("{}")))
                        .statusCode())
                .isEqualTo(200);
        redirect(LOGIN + "https://other.invalid");
        assertThat(redirect(CALLBACK + "wrong")).isEqualTo(ORIGIN + "/vi/cart?error=authentication");
    }

    @Test
    void refreshOnceFenceWritesAndConsumeLogoutOnce() throws Exception {
        login();
        var first = browser.sendAsync(request(SESSION).build(), HttpResponse.BodyHandlers.ofString());
        var session = send(request(SESSION));
        assertThat(first.join().statusCode()).isEqualTo(200);
        assertThat(session.body()).contains(SUBJECT, "Shopper").doesNotContain("access_token", "refresh_token");
        assertThat(refreshes).hasValue(1);
        String csrf = JSON.readTree(session.body()).get("csrfToken").asString();
        assertThat(send(write(CART, "PUT", SUBJECT, "wrong")).statusCode()).isEqualTo(403);
        String other = UUID.randomUUID().toString();
        assertThat(send(write(CART, "PUT", other, csrf)).body()).contains("CART_SESSION_CHANGED");
        assertThat(send(write(CART + "/imports", "POST", other, csrf)).statusCode())
                .isEqualTo(409);
        assertThat(send(request(CART).header("X-Storefront-Subject", other)).statusCode())
                .isEqualTo(409);
        assertThat(writes).hasValue(0);
        assertThat(send(write(CART, "PUT", SUBJECT, csrf)).statusCode()).isEqualTo(200);
        assertThat(writes).hasValue(1);
        var logout = send(request("/api/storefront/logout")
                .header("Origin", ORIGIN)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "lang=en&_csrf=" + URLEncoder.encode(csrf, StandardCharsets.UTF_8))));
        assertThat(logout.statusCode()).isEqualTo(303);
        String location = logout.headers().firstValue("Location").orElseThrow();
        assertThat(location).startsWith(issuer + "/connect/logout?");
        assertThat(SignedJWT.parse(parameter(location, "id_token_hint"))
                        .getJWTClaimsSet()
                        .getIntegerClaim("rotation"))
                .isEqualTo(1);
        String callback = "/bff/storefront/logout/callback?state=" + parameter(location, "state");
        assertThat(redirect(callback)).isEqualTo(ORIGIN + "/en/cart?logout=complete");
        assertThat(redirect(callback)).isEqualTo(ORIGIN + "/vi/cart?logout=unconfirmed");
        assertThat(send(request(CART)).statusCode()).isEqualTo(401);
    }

    @Test
    void switchedBrowserAccountRejectsOriginalSubjectAndCsrf() throws Exception {
        login();
        String csrf =
                JSON.readTree(send(request(SESSION)).body()).get("csrfToken").asString();
        account = UUID.randomUUID().toString();
        login();
        assertThat(send(request(SESSION)).body()).contains(account);
        assertThat(send(write(CART, "PUT", SUBJECT, csrf)).statusCode()).isEqualTo(409);
        assertThat(send(write(CART + "/imports", "POST", SUBJECT, csrf)).body()).contains("CART_SESSION_CHANGED");
        assertThat(writes).hasValue(0);
    }

    @Test
    void expiredLogoutCannotClaimSuccess() throws Exception {
        String state = UUID.randomUUID().toString();
        String key = "storefront:logout:" + state;
        assertThat(REDIS.execInContainer("redis-cli", "SET", key, "en").getExitCode())
                .isZero();
        assertThat(REDIS.execInContainer("redis-cli", "EXPIRE", key, "0")
                        .getStdout()
                        .trim())
                .isEqualTo("1");
        assertThat(redirect("/bff/storefront/logout/callback?state=" + state))
                .isEqualTo(ORIGIN + "/vi/cart?logout=unconfirmed");
    }

    @Test
    void ambiguousRotationCannotRetryOrReachEcommerce() throws Exception {
        login();
        failRefresh = true;
        assertThat(send(request(CART)).statusCode()).isEqualTo(401);
        assertThat(send(request(CART)).statusCode()).isEqualTo(401);
        assertThat(refreshes).hasValue(1);
        assertThat(writes).hasValue(0);
    }

    @Test
    void checkoutPreservesCapabilitiesAndDoesNotRetryLostPlacement() throws Exception {
        String orders = "/api/storefront/customer/shops/" + SHOP + "/orders";
        assertThat(send(request(orders + "/" + SHOP)).statusCode()).isEqualTo(401);
        login("/en/shops/" + SHOP + "/checkout");
        var session = send(request(SESSION));
        assertThat(session.body())
                .contains("customer-order:create", "customer-order:read", "cart:read")
                .doesNotContain("\"order:create\"");
        String csrf = JSON.readTree(session.body()).get("csrfToken").asString();
        assertThat(send(write(orders, "POST", SUBJECT, "invalid")).statusCode()).isEqualTo(403);
        assertThat(send(write(orders, "POST", SUBJECT, csrf).setHeader("Origin", "https://evil.example"))
                        .statusCode())
                .isEqualTo(403);
        assertThat(send(write(orders, "POST", SHOP, csrf)).statusCode()).isEqualTo(409);
        assertThat(writes).hasValue(0);
        assertThat(send(write(orders, "POST", SUBJECT, csrf)).statusCode()).isEqualTo(201);
        drop = true;
        assertThat(send(write(orders, "POST", SUBJECT, csrf)).statusCode()).isEqualTo(502);
        assertThat(writes).hasValue(2);
    }
}
