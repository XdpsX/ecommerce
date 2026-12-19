package com.ecommerce.api.shared.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.ecommerce.api.shared.error.MediaDependencyException;
import com.sun.net.httpserver.HttpServer;

class MediaMetadataTransportTest {
    @Test
    void sendsBearerToFixedMetadataPathAndReturnsResponseBody() throws Exception {
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            path.set(exchange.getRequestURI().toString());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = "{\"status\":\"READY\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(server)) {
            UUID id = UUID.randomUUID();
            var response = transport.get(id, "opaque-token");
            assertThat(response.status()).isEqualTo(200);
            assertThat(new String(response.body(), StandardCharsets.UTF_8)).isEqualTo("{\"status\":\"READY\"}");
            assertThat(path.get()).isEqualTo("/api/admin/media/" + id);
            assertThat(authorization.get()).isEqualTo("Bearer opaque-token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void doesNotFollowRedirectsAndRejectsOversizedMetadata() throws Exception {
        AtomicInteger redirected = new AtomicInteger();
        HttpServer server = server(exchange -> {
            if (exchange.getRequestURI().getPath().startsWith("/redirect")) {
                redirected.incrementAndGet();
                exchange.sendResponseHeaders(200, -1);
            } else {
                exchange.getResponseHeaders().add("Location", "/redirect-target");
                exchange.sendResponseHeaders(302, -1);
            }
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(server)) {
            assertThat(transport.get(UUID.randomUUID(), "token").status()).isEqualTo(302);
            assertThat(redirected).hasValue(0);
        } finally {
            server.stop(0);
        }

        HttpServer oversized = server(exchange -> {
            byte[] body = new byte[65_537];
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(oversized)) {
            assertThatThrownBy(() -> transport.get(UUID.randomUUID(), "token"))
                    .isInstanceOf(MediaDependencyException.class);
        } finally {
            oversized.stop(0);
        }
    }

    @Test
    void rejectsUntrustedOriginsAndMapsConnectionFailureToUnavailable() throws Exception {
        assertThatThrownBy(() -> new MediaMetadataTransport("https://user:secret@media.example.test/path"))
                .isInstanceOf(IllegalStateException.class);

        HttpServer server = server(exchange -> exchange.close());
        int port = server.getAddress().getPort();
        server.stop(0);
        try (MediaMetadataTransport transport = new MediaMetadataTransport("http://127.0.0.1:" + port)) {
            assertThatThrownBy(() -> transport.get(UUID.randomUUID(), "token"))
                    .isInstanceOf(MediaDependencyException.class);
        }
    }

    private static MediaMetadataTransport transport(HttpServer server) {
        return new MediaMetadataTransport(
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", handler);
        server.start();
        return server;
    }
}
