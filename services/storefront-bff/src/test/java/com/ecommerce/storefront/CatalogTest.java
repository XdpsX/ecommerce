package com.ecommerce.storefront;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CatalogTest {
    static HttpServer api;
    static final LinkedBlockingQueue<HttpExchange> requests = new LinkedBlockingQueue<>();

    @LocalServerPort
    int port;

    final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void backend(DynamicPropertyRegistry properties) throws IOException {
        api = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        api.createContext("/", request -> {
            try (request) {
                requests.add(request);
                String query = request.getRequestURI().getQuery();
                int status = "page=1".equals(query) ? 302 : "page=2".equals(query) ? 404 : 200;
                request.getResponseHeaders().set("Location", "/api/admin");
                request.getResponseHeaders().set("Content-Type", "application/json");
                request.getResponseHeaders().set("Set-Cookie", "session=downstream");
                request.sendResponseHeaders(status, 2);
                request.getResponseBody().write("{}".getBytes());
            }
        });
        api.start();
        properties.add(
                "storefront.ecommerce-uri",
                () -> "http://127.0.0.1:" + api.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        api.stop(0);
    }

    @BeforeEach
    void reset() {
        requests.clear();
    }

    HttpResponse<String> send(String method, String path) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .header("Cookie", "session=browser")
                        .header("Authorization", "Bearer token")
                        .header("X-User", "admin")
                        .method(method, HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void publicReadsRebuildUrisAndDropCredentials() throws Exception {
        UUID shop = UUID.randomUUID();
        var response = send(
                "GET", "/api/storefront/products?q=A%2BB%26x%3D1&inStock=true&shopId=" + shop + "&page=3&admin=true");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{}");
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
        assertThat(response.headers().firstValue("Location")).isEmpty();
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var req = requests.remove();
        assertThat(req.getRequestURI().toString())
                .isEqualTo("/api/public/products?page=3&inStock=true&q=A%2BB%26x%3D1&shopId=" + shop);
        assertThat(req.getRequestHeaders()).doesNotContainKeys("Cookie", "Authorization", "X-User");
        var path = "/shops/" + shop + "/products/" + UUID.randomUUID();
        assertThat(send("GET", "/api/storefront" + path).statusCode()).isEqualTo(200);
        assertThat(requests.remove().getRequestURI().getPath()).isEqualTo("/api/public" + path);
    }

    @Test
    void rejectsManagementAndWritesBeforeCallingEcommerce() throws Exception {
        assertThat(send("GET", "/api/storefront/admin/shops").statusCode()).isEqualTo(404);
        assertThat(send("GET", "/api/storefront/shops/not-a-shop/products/abc").statusCode())
                .isEqualTo(400);
        assertThat(send("POST", "/api/storefront/products").statusCode()).isEqualTo(405);
        assertThat(requests).isEmpty();
    }

    @Test
    void redirectsAndPrivateErrorBodiesDoNotReachStorefront() throws Exception {
        assertThat(send("GET", "/api/storefront/shops?page=1").statusCode()).isEqualTo(502);
        var missing = send("GET", "/api/storefront/shops?page=2");
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(missing.body()).isEmpty();
        assertThat(requests).hasSize(2);
    }
}
