package com.ecommerce.api.order;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.ecommerce.api.cart.CartInput;
import com.ecommerce.api.cart.CartService;
import com.ecommerce.api.inventory.OrderFixture;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.sun.net.httpserver.HttpServer;

abstract class CustomerOrderFixture extends OrderFixture {
    static final String CREATE = "customer-order:create";
    static final String READ = "customer-order:read";
    static final String INDEX = "/api/customer/orders";
    private static final String ISSUER = "https://identity.test";
    private static HttpServer jwks;
    private static NimbusJwtEncoder encoder;

    @DynamicPropertySource
    static void identity(DynamicPropertyRegistry registry) throws Exception {
        var key = new RSAKeyGenerator(2048).keyID("customer-tests").generate();
        encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        byte[] json = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/jwks", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        });
        jwks.start();
        registry.add("identity.issuer", () -> ISSUER);
        registry.add(
                "identity.jwk-set-uri",
                () -> "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks");
    }

    @AfterAll
    static void stopIdentity() {
        jwks.stop(0);
    }

    @Autowired
    CartService carts;

    final UUID customer = UUID.randomUUID();
    String orders;
    UUID product;

    @BeforeEach
    void setupCart() {
        orders = "/api/customer/shops/" + shop + "/orders";
        product = product(sku);
        carts.replace(customer, shop, cart(0, sku, 2));
    }

    UUID product(UUID id) {
        return jdbc.queryForObject("SELECT product_id FROM skus WHERE id=?", UUID.class, id);
    }

    CartInput cart(long version, UUID id, int quantity) {
        return new CartInput(version, null, Map.of(id, new CartInput.Line(product(id), id, quantity)));
    }

    ResultActions asCustomer(MockHttpServletRequestBuilder request, UUID subject, String permission) throws Exception {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(subject.toString())
                .audience(List.of("storefront-api"))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("scope", "storefront.api")
                .claim("roles", List.of("CUSTOMER"))
                .claim("permissions", List.of(permission))
                .build();
        var token = encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    ResultActions submit(UUID subject, String body) throws Exception {
        return asCustomer(
                post(orders)
                        .header("X-Storefront-Subject", subject)
                        .contentType("application/json")
                        .content(body),
                subject,
                CREATE);
    }

    ResultActions fetch(UUID subject, String path) throws Exception {
        return asCustomer(get(path).header("X-Storefront-Subject", subject), subject, READ);
    }

    String checkout(UUID id, long version, String... lines) {
        return place(id, lines).replace("\"orderId\"", "\"expectedCartVersion\":" + version + ",\"orderId\"");
    }

    String request() {
        return checkout(command, 1, line(sku, 2));
    }

    int reserved() {
        return jdbc.queryForObject("SELECT sum(reserved) FROM inventory_balances", Integer.class);
    }
}
